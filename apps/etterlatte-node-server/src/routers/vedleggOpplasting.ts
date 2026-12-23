import { PassThrough } from 'node:stream'
import type { Request, RequestHandler, Response } from 'express'
import fetch from 'node-fetch'
import { oasis, type Tokentjenester } from '../auth/tokentjenester'
import { logger } from '../monitoring/logger'
import { getHeaderTokenReq } from '../proxy'

/** Som i innsendt-soeknad: 10 MiB per fil pluss 64 KiB til multipart-grenser og felt. */
export const MAKS_OPPLASTING_BYTES = 10 * 1024 * 1024 + 64 * 1024

/** Over ClamAV-timeouten i innsendt-soeknad (95 s) og under `haproxy.org/timeout-server` (120 s). */
const STANDARD_TIMEOUT_MS = 110_000

interface Oppsett {
    host: string
    audience: string
    kilde: string
    tokentjenester?: Tokentjenester
    timeoutMs?: number
}

function erMultipart(contentType: string | undefined): contentType is string {
    return contentType?.split(';', 1)[0].trim().toLowerCase() === 'multipart/form-data'
}

function lesContentLength(verdi: string | undefined): number | undefined {
    return verdi && /^\d+$/.test(verdi) ? Number(verdi) : undefined
}

/**
 * `POST {basePath}/api/api/vedlegg`: strømmer multipart-requesten uendret til `POST /api/vedlegg` i innsendt-soeknad
 * med TokenX-token. Den generelle proxyen sender bare JSON. Logger aldri fnr, filnavn eller filinnhold.
 */
export function vedleggOpplasting({
    host,
    audience,
    kilde,
    tokentjenester = oasis,
    timeoutMs = STANDARD_TIMEOUT_MS,
}: Oppsett): RequestHandler {
    return async (req: Request, res: Response) => {
        const idportenToken = getHeaderTokenReq(req)
        if (!idportenToken) {
            res.sendStatus(401)
            return
        }

        const lengde = lesContentLength(req.headers['content-length'])
        if (lengde === undefined) {
            res.sendStatus(411)
            return
        }
        if (lengde > MAKS_OPPLASTING_BYTES) {
            logger.info(`Opplasting av vedlegg avvist: ${lengde} byte er over grensen`)
            res.status(413).json({ kode: 'FOR_STOR' })
            return
        }
        const contentType = req.headers['content-type']
        if (!erMultipart(contentType)) {
            res.sendStatus(415)
            return
        }

        let tokenxToken: string
        try {
            const validering = await tokentjenester.validateIdportenToken(idportenToken)
            if (!validering.ok) {
                logger.warn('Opplasting av vedlegg: ugyldig ID-porten-token')
                res.sendStatus(401)
                return
            }
            if (res.destroyed) return

            const obo = await tokentjenester.requestTokenxOboToken(idportenToken, audience)
            if (!obo.ok) {
                logger.error('Opplasting av vedlegg: henting av TokenX-token feilet')
                res.sendStatus(502)
                return
            }
            tokenxToken = obo.token
        } catch {
            logger.error('Opplasting av vedlegg: feil i autentiseringstjenesten')
            res.sendStatus(502)
            return
        }
        if (res.destroyed) return

        const params = new URLSearchParams({ kilde })
        if (typeof req.query.dokumenttype === 'string') params.set('dokumenttype', req.query.dokumenttype)

        const headers: Record<string, string> = {
            authorization: `Bearer ${tokenxToken}`,
            'content-type': contentType,
            'content-length': String(lengde),
            accept: 'application/json',
        }
        const korrelasjonsId = logger.defaultMeta?.x_correlation_id
        if (korrelasjonsId) headers.x_correlation_id = String(korrelasjonsId)

        await stroemOpplasting(req, res, { url: `${host}/api/vedlegg?${params}`, headers, lengde, timeoutMs })
    }
}

interface Videresending {
    url: string
    headers: Record<string, string>
    lengde: number
    timeoutMs: number
}

async function stroemOpplasting(
    req: Request,
    res: Response,
    { url, headers, lengde, timeoutMs }: Videresending
): Promise<void> {
    const kontroller = new AbortController()
    let tidsavbrudd = false
    const timer = setTimeout(() => {
        tidsavbrudd = true
        kontroller.abort()
    }, timeoutMs)
    const avbrytVedKlientbrudd = () => {
        if (!res.writableEnded) kontroller.abort()
    }
    res.on('close', avbrytVedKlientbrudd)

    // Vi kan avbryte videresendingen uten å lukke forbindelsen til klienten.
    const kropp = new PassThrough()
    req.pipe(kropp)

    const start = Date.now()
    try {
        const svar = await fetch(url, {
            method: 'POST',
            body: kropp,
            headers,
            redirect: 'manual',
            signal: kontroller.signal,
        })
        const innhold = Buffer.from(await svar.arrayBuffer())

        const melding = `Opplasting av vedlegg: ${svar.status} etter ${Date.now() - start} ms (${lengde} byte)`
        if (svar.status >= 500) logger.error(melding)
        else logger.info(melding)

        const svarType = svar.headers.get('content-type')
        if (svarType) res.set('Content-Type', svarType)
        res.status(svar.status).send(innhold)
    } catch {
        if (tidsavbrudd) {
            logger.error(`Opplasting av vedlegg: tidsavbrudd etter ${timeoutMs} ms (${lengde} byte)`)
            if (!res.headersSent) res.sendStatus(504)
        } else if (res.destroyed) {
            logger.info(`Opplasting av vedlegg avbrutt av klienten etter ${Date.now() - start} ms`)
        } else {
            logger.error('Opplasting av vedlegg feilet mot innsendt-soeknad')
            if (!res.headersSent) res.sendStatus(502)
        }
    } finally {
        clearTimeout(timer)
        res.off('close', avbrytVedKlientbrudd)
        if (!req.readableEnded) {
            // Tøm resten av forespørselen så klienten kan bruke forbindelsen på nytt.
            req.unpipe(kropp)
            req.resume()
        }
        kropp.destroy()
    }
}
