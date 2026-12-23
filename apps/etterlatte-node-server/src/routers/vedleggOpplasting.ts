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

const erMultipart = (contentType: string | undefined): contentType is string =>
    contentType?.split(';')[0].trim().toLowerCase() === 'multipart/form-data'

const lesContentLength = (verdi: string | undefined) => (verdi && /^\d+$/.test(verdi) ? Number(verdi) : undefined)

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
        const avvis = (status: number, kode?: string) => {
            if (kode) res.status(status).json({ kode })
            else res.sendStatus(status)
        }

        const idportenToken = getHeaderTokenReq(req)
        if (!idportenToken) return avvis(401)

        const lengde = lesContentLength(req.headers['content-length'])
        if (lengde === undefined) return avvis(411)
        if (lengde > MAKS_OPPLASTING_BYTES) {
            logger.info(`Opplasting av vedlegg avvist: ${lengde} byte er over grensen`)
            return avvis(413, 'FOR_STOR')
        }
        const contentType = req.headers['content-type']
        if (!erMultipart(contentType)) return avvis(415)

        let tokenxToken: string
        try {
            const validering = await tokentjenester.validateIdportenToken(idportenToken)
            if (!validering.ok) {
                logger.warn('Opplasting av vedlegg: ugyldig ID-porten-token')
                return avvis(401)
            }
            if (res.destroyed) return

            const obo = await tokentjenester.requestTokenxOboToken(idportenToken, audience)
            if (!obo.ok) {
                logger.error('Opplasting av vedlegg: henting av TokenX-token feilet')
                return avvis(502)
            }
            tokenxToken = obo.token
        } catch {
            logger.error('Opplasting av vedlegg: feil i autentiseringstjenesten')
            return avvis(502)
        }
        if (res.destroyed) return

        const params = new URLSearchParams({ kilde })
        if (typeof req.query.dokumenttype === 'string') params.set('dokumenttype', req.query.dokumenttype)

        const kontroller = new AbortController()
        let tidsavbrudd = false
        const timer = setTimeout(() => {
            tidsavbrudd = true
            kontroller.abort()
        }, timeoutMs)
        // Klienten har lukket forbindelsen før vi svarte.
        const vedLukking = () => {
            if (!res.writableEnded) kontroller.abort()
        }
        res.on('close', vedLukking)

        const headers: Record<string, string> = {
            authorization: `Bearer ${tokenxToken}`,
            'content-type': contentType,
            'content-length': String(lengde),
            accept: 'application/json',
        }
        const korrelasjonsId = logger.defaultMeta?.x_correlation_id
        if (korrelasjonsId) headers.x_correlation_id = String(korrelasjonsId)

        // Mellomledd: feil mot innsendt-soeknad skal ikke rive ned forbindelsen fra klienten, og requesten dit
        // skal ikke avsluttes som om hele fila var sendt hvis vi slutter å lese fra klienten.
        const kropp = new PassThrough()
        req.pipe(kropp)

        const start = Date.now()
        try {
            const svar = await fetch(`${host}/api/vedlegg?${params}`, {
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
                if (!res.headersSent) avvis(504)
            } else if (res.destroyed) {
                logger.info(`Opplasting av vedlegg avbrutt av klienten etter ${Date.now() - start} ms`)
            } else {
                logger.error('Opplasting av vedlegg feilet mot innsendt-soeknad')
                if (!res.headersSent) avvis(502)
            }
        } finally {
            clearTimeout(timer)
            res.off('close', vedLukking)
            // Svarte innsendt-soeknad før hele fila var lest, blir keep-alive-forbindelsen fra klienten hengende.
            // Vi leser og kaster resten, som er begrenset av content-length.
            if (!req.readableEnded) {
                req.unpipe(kropp)
                req.resume()
            }
            kropp.destroy()
        }
    }
}
