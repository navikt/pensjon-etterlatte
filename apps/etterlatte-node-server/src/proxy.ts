import type { Request, Response } from 'express'
import fetch, { type RequestInit } from 'node-fetch'
import { oasis, type Tokentjenester } from './auth/tokentjenester'
import { logger } from './monitoring/logger'

const isEmpty = (obj: any) => !obj || !Object.keys(obj).length

const statuserUtenFeillogg = [200, 201, 204, 404, 409]

interface Oppsett {
    host: string
    audience: string
    kilde: string
    tokentjenester?: Tokentjenester
}

async function prepareSecuredRequest(
    req: Request,
    token: string,
    audience: string,
    tokentjenester: Tokentjenester
): Promise<RequestInit> {
    const validation = await tokentjenester.validateIdportenToken(token)
    if (!validation.ok) {
        logger.error('Validering av token feilet: ', validation.error)
        throw validation.error
    }

    const obo = await tokentjenester.requestTokenxOboToken(token, audience)
    if (!obo.ok) {
        logger.error('Henting av obo-token feilet: ', obo.error)
        throw obo.error
    }

    const headers: any = {
        ...req.headers,
        authorization: `Bearer ${obo.token}`,
        x_correlation_id: logger.defaultMeta.x_correlation_id,
    }

    let body: string | undefined
    if (!isEmpty(req.body) && req.method === 'POST') {
        const imageTag = process.env.NAIS_APP_IMAGE?.replace(/^.*:(.*)/, '$1')
        if (req.path === '/api/soeknad') {
            const soeknader: any[] = req.body.soeknader.map((soeknad: any) => ({
                ...soeknad,
                imageTag,
            }))
            body = JSON.stringify({ soeknader })
        } else {
            body = JSON.stringify(req.body)
        }
    }

    return {
        method: req.method,
        body,
        headers,
    }
}

export default function proxy({
    host,
    audience,
    kilde,
    tokentjenester = oasis,
}: Oppsett): (req: Request, res: Response) => Promise<void> {
    return async (req: Request, res: Response) => {
        try {
            const token = getHeaderTokenReq(req)
            if (!token) {
                res.sendStatus(401)
                return
            }
            const request = await prepareSecuredRequest(req, token, audience, tokentjenester)

            const params = new URLSearchParams({
                ...req.query,
                kilde,
            })

            const response = await fetch(`${host}${req.path}?${params}`, request)

            const melding = sanitize(`${response.status} ${response.statusText}: ${req.method} ${req.path}`)
            if (statuserUtenFeillogg.includes(response.status)) {
                logger.info(melding)
            } else {
                logger.error(melding)
            }

            res.status(response.status).send(await response.text())
        } catch (error) {
            logger.error(sanitize(`Feilet kall (${req.method} - ${req.path}): `), error)

            res.status(500).send('Error')
        }
    }
}

export const getHeaderTokenReq = (req: Request) => {
    const { authorization } = req.headers
    return authorization?.split(' ')[1]
}

function sanitize(value: string) {
    return value.replace(/[\n\r]/g, '')
}
