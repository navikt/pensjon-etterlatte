import assert from 'node:assert/strict'
import http, { type IncomingHttpHeaders, type Server } from 'node:http'
import type { AddressInfo } from 'node:net'
import { after, before, beforeEach, describe, test } from 'node:test'
import parser from 'body-parser'
import express from 'express'
import type { Tokentjenester } from './auth/tokentjenester'
import { logger } from './monitoring/logger'
import proxy from './proxy'

const VEDLEGG_ID = 'b3c1f6a2-0000-4000-8000-000000000001'

interface Mottatt {
    method: string
    url: string
    headers: IncomingHttpHeaders
    body: string
}

const lytt = (server: Server) =>
    new Promise<number>((resolve) => server.listen(0, () => resolve((server.address() as AddressInfo).port)))

const lukk = (server: Server) => new Promise<void>((resolve) => server.close(() => resolve()))

describe('proxy for vedlegg og innsending', () => {
    let innsendtSoeknad: Server
    let app: Server
    let base: string
    let mottatt: Mottatt[]
    let upstreamSvar: { status: number; body?: string }
    let oboAudiences: string[]

    const tokentjenester: Tokentjenester = {
        validateIdportenToken: async () => ({ ok: true, payload: {} }),
        requestTokenxOboToken: async (_token: string, audience: string) => {
            oboAudiences.push(audience)
            return { ok: true, token: 'tokenx-token' }
        },
    }

    before(async () => {
        innsendtSoeknad = http.createServer((req, res) => {
            let body = ''
            req.setEncoding('utf8')
            req.on('data', (del: string) => {
                body += del
            })
            req.on('end', () => {
                mottatt.push({ method: req.method ?? '', url: req.url ?? '', headers: req.headers, body })
                if (upstreamSvar.body) res.writeHead(upstreamSvar.status, { 'content-type': 'application/json' })
                else res.writeHead(upstreamSvar.status)
                res.end(upstreamSvar.body)
            })
        })
        const upstreamPort = await lytt(innsendtSoeknad)

        const express_ = express()
        express_.use(parser.json())
        express_.use(
            '/soknad/api',
            proxy({
                host: `http://localhost:${upstreamPort}`,
                audience: 'dev-gcp:etterlatte:innsendt-soeknad',
                kilde: 'forlenget-omstillingsstoenad-ui',
                tokentjenester,
            })
        )
        app = http.createServer(express_)
        base = `http://localhost:${await lytt(app)}/soknad/api`

        for (const t of logger.transports) t.silent = true
    })

    after(async () => {
        for (const t of logger.transports) t.silent = false
        app.closeAllConnections()
        innsendtSoeknad.closeAllConnections()
        await Promise.all([lukk(app), lukk(innsendtSoeknad)])
    })

    beforeEach(() => {
        mottatt = []
        oboAudiences = []
        upstreamSvar = { status: 200 }
    })

    const auth = { authorization: 'Bearer idporten-token' }

    test('GET /api/vedlegg går videre med kilde og TokenX-token', async () => {
        const liste = [{ id: VEDLEGG_ID, filnavn: 'a.pdf', dokumenttype: 'UTDANNING', stoerrelse: 3, antallSider: 1 }]
        upstreamSvar = { status: 200, body: JSON.stringify(liste) }

        const svar = await fetch(`${base}/api/vedlegg?kilde=noe-annet`, { headers: auth })

        assert.equal(svar.status, 200)
        assert.deepEqual(await svar.json(), liste)
        assert.equal(mottatt[0].method, 'GET')
        const url = new URL(mottatt[0].url, 'http://x')
        assert.equal(url.pathname, '/api/vedlegg')
        assert.equal(url.searchParams.get('kilde'), 'forlenget-omstillingsstoenad-ui')
        assert.equal(mottatt[0].headers.authorization, 'Bearer tokenx-token')
        assert.deepEqual(oboAudiences, ['dev-gcp:etterlatte:innsendt-soeknad'])
    })

    test('DELETE /api/vedlegg/{id} går videre og gir 204', async () => {
        upstreamSvar = { status: 204 }

        const svar = await fetch(`${base}/api/vedlegg/${VEDLEGG_ID}`, { method: 'DELETE', headers: auth })

        assert.equal(svar.status, 204)
        assert.equal(mottatt[0].method, 'DELETE')
        const url = new URL(mottatt[0].url, 'http://x')
        assert.equal(url.pathname, `/api/vedlegg/${VEDLEGG_ID}`)
        assert.equal(url.searchParams.get('kilde'), 'forlenget-omstillingsstoenad-ui')
    })

    test('DELETE /api/vedlegg/{id} videreformidler 409 når søknaden er sendt inn', async () => {
        upstreamSvar = { status: 409 }

        const svar = await fetch(`${base}/api/vedlegg/${VEDLEGG_ID}`, { method: 'DELETE', headers: auth })

        assert.equal(svar.status, 409)
    })

    test('POST /api/soeknad sender JSON og videreformidler 422 med VEDLEGG_IKKE_STOETTET', async () => {
        const kode = 'VEDLEGG_IKKE_STOETTET'
        upstreamSvar = { status: 422, body: JSON.stringify({ kode }) }
        const soeknader = [{ type: 'FORLENGET_OMSTILLINGSSTOENAD' }]

        const svar = await fetch(`${base}/api/soeknad`, {
            method: 'POST',
            headers: { ...auth, 'content-type': 'application/json' },
            body: JSON.stringify({ soeknader }),
        })

        assert.equal(svar.status, 422)
        assert.deepEqual(JSON.parse(await svar.text()), { kode })
        assert.deepEqual(JSON.parse(mottatt[0].body).soeknader[0].type, soeknader[0].type)
    })
})
