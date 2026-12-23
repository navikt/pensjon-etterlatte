import assert from 'node:assert/strict'
import { once } from 'node:events'
import http, { type IncomingHttpHeaders, type Server } from 'node:http'
import net, { type AddressInfo } from 'node:net'
import { after, afterEach, before, beforeEach, describe, test } from 'node:test'
import express from 'express'
import Transport from 'winston-transport'
import type { Tokentjenester } from '../auth/tokentjenester'
import { logger } from '../monitoring/logger'
import { MAKS_OPPLASTING_BYTES, vedleggOpplasting } from './vedleggOpplasting'

const FNR = '24014021406'
const FILNAVN = 'studieplan-ola-nordmann.pdf'
const GRENSE = '----testgrense'

const multipart = (innhold: Buffer, filnavn = FILNAVN) =>
    Buffer.concat([
        Buffer.from(
            `--${GRENSE}\r\nContent-Disposition: form-data; name="file"; filename="${filnavn}"\r\n` +
                'Content-Type: application/pdf\r\n\r\n'
        ),
        innhold,
        Buffer.from(`\r\n--${GRENSE}--\r\n`),
    ])

interface Mottatt {
    url: string
    headers: IncomingHttpHeaders
    body: Buffer
}

interface Svar {
    status: number
    headers: IncomingHttpHeaders
    body: string
    forbindelse: net.Socket | null
}

const lytt = (server: Server) =>
    new Promise<number>((resolve) => server.listen(0, () => resolve((server.address() as AddressInfo).port)))

const lukk = (server: Server) => new Promise<void>((resolve) => server.close(() => resolve()))

/** Sender med node:http, så vi selv bestemmer content-length og chunking. */
const send = (
    port: number,
    headers: Record<string, string>,
    body?: Buffer | Buffer[],
    sti = '/soknad/api/api/vedlegg?dokumenttype=UTDANNING&kilde=noe-annet',
    agent?: http.Agent
) =>
    new Promise<Svar>((resolve, reject) => {
        const req = http.request({ port, path: sti, method: 'POST', headers, agent }, (res) => {
            const forbindelse = res.socket
            const deler: Buffer[] = []
            res.on('data', (d) => deler.push(d))
            res.on('error', reject)
            res.on('end', () => {
                resolve({
                    status: res.statusCode!,
                    headers: res.headers,
                    body: Buffer.concat(deler).toString(),
                    forbindelse,
                })
            })
        })
        req.on('error', reject)
        for (const del of Array.isArray(body) ? body : body ? [body] : []) req.write(del)
        req.end()
    })

/** Sender bare headerne og starten på fila, som en klient som stopper når svaret kommer. */
const sendBareHeadere = (port: number, headers: Record<string, string>) =>
    new Promise<{ status: number; body: string }>((resolve, reject) => {
        const socket = net.connect(port, 'localhost')
        let mottatt = Buffer.alloc(0)
        socket.on('data', (d) => {
            mottatt = Buffer.concat([mottatt, d])
            const tekst = mottatt.toString()
            const [hode, body = ''] = tekst.split('\r\n\r\n')
            const lengde = Number(/content-length: (\d+)/i.exec(hode)?.[1] ?? 0)
            if (tekst.includes('\r\n\r\n') && Buffer.byteLength(body) >= lengde) {
                socket.destroy()
                resolve({ status: Number(hode.split(' ')[1]), body })
            }
        })
        socket.on('error', reject)
        const linjer = Object.entries(headers).map(([navn, verdi]) => `${navn}: ${verdi}`)
        socket.write(
            ['POST /soknad/api/api/vedlegg?dokumenttype=UTDANNING HTTP/1.1', 'host: localhost', ...linjer, '', ''].join(
                '\r\n'
            )
        )
        socket.write('--start-paa-fila')
    })

class Loggfanger extends Transport {
    meldinger: string[] = []
    nivaaer: string[] = []
    log(info: { [key: symbol]: string }, next: () => void): void {
        this.meldinger.push(JSON.stringify(info))
        this.nivaaer.push(info[Symbol.for('level')])
        this.emit('melding')
        next()
    }
}

describe('vedleggOpplasting', () => {
    let innsendtSoeknad: Server
    let app: Server
    let appPort: number
    let mottatt: Mottatt[]
    let upstreamSvar: (req: http.IncomingMessage, res: http.ServerResponse, body: Buffer) => void
    let svarFoerBody: ((res: http.ServerResponse) => void) | undefined
    let vedUpstreamRequest: ((req: http.IncomingMessage) => void) | undefined
    let tokentjenester: Tokentjenester & { kall: string[] }
    let timeoutMs: number
    const loggfanger = new Loggfanger()

    before(async () => {
        innsendtSoeknad = http.createServer((req, res) => {
            vedUpstreamRequest?.(req)
            if (svarFoerBody) {
                mottatt.push({ url: req.url!, headers: req.headers, body: Buffer.alloc(0) })
                svarFoerBody(res)
                req.resume()
                return
            }
            const deler: Buffer[] = []
            req.on('data', (d) => deler.push(d))
            req.on('end', () => {
                const body = Buffer.concat(deler)
                mottatt.push({ url: req.url!, headers: req.headers, body })
                upstreamSvar(req, res, body)
            })
        })
        const upstreamPort = await lytt(innsendtSoeknad)

        const express_ = express()
        express_.post('/soknad/api/api/vedlegg', (req, res, next) =>
            vedleggOpplasting({
                host: `http://localhost:${upstreamPort}`,
                audience: 'dev-gcp:etterlatte:innsendt-soeknad',
                kilde: 'utvidet-omstillingsstoenad-ui',
                tokentjenester,
                timeoutMs,
            })(req, res, next)
        )
        app = http.createServer(express_)
        appPort = await lytt(app)

        for (const t of logger.transports) t.silent = true
        logger.add(loggfanger)
    })

    after(async () => {
        logger.remove(loggfanger)
        for (const t of logger.transports) t.silent = false
        app.closeAllConnections()
        innsendtSoeknad.closeAllConnections()
        await Promise.all([lukk(app), lukk(innsendtSoeknad)])
    })

    beforeEach(() => {
        mottatt = []
        svarFoerBody = undefined
        vedUpstreamRequest = undefined
        loggfanger.meldinger = []
        loggfanger.nivaaer = []
        timeoutMs = 5_000
        upstreamSvar = (_req, res) => {
            res.writeHead(201, { 'content-type': 'application/json' })
            res.end(
                JSON.stringify({
                    id: 'b3c1f6a2-0000-4000-8000-000000000001',
                    filnavn: FILNAVN,
                    dokumenttype: 'UTDANNING',
                    stoerrelse: 3,
                    antallSider: 1,
                })
            )
        }
        const kall: string[] = []
        tokentjenester = {
            kall,
            validateIdportenToken: async (token: string) => {
                kall.push(`valider:${token}`)
                return token === 'idporten-token'
                    ? { ok: true, payload: { pid: FNR } }
                    : { ok: false, error: new Error(`ugyldig ${FNR}`), errorType: 'unknown' as const }
            },
            requestTokenxOboToken: async (token: string, audience: string) => {
                kall.push(`obo:${token}:${audience}`)
                return { ok: true, token: 'tokenx-token' }
            },
        }
    })

    afterEach(() => {
        const logg = loggfanger.meldinger.join('\n')
        assert.ok(!logg.includes(FNR), `fnr i loggen: ${logg}`)
        assert.ok(!logg.includes(FILNAVN), `filnavn i loggen: ${logg}`)
        assert.ok(!logg.includes('%PDF'), `filinnhold i loggen: ${logg}`)
    })

    const gyldigeHeaders = (body: Buffer) => ({
        authorization: 'Bearer idporten-token',
        'content-type': `multipart/form-data; boundary=${GRENSE}`,
        'content-length': String(body.length),
    })

    test('strømmer fila uendret med TokenX-token og bare nødvendige headere', async () => {
        const body = multipart(Buffer.from('%PDF-1.7 innhold'))
        const svar = await send(
            appPort,
            {
                ...gyldigeHeaders(body),
                cookie: 'io.nais.wonderwall.session=hemmelig',
                'x-annen-header': 'skal-ikke-med',
            },
            body
        )

        assert.equal(svar.status, 201)
        assert.match(String(svar.headers['content-type']), /^application\/json/)
        assert.equal(JSON.parse(svar.body).filnavn, FILNAVN)

        assert.equal(mottatt.length, 1)
        const [kall] = mottatt
        assert.ok(kall.body.equals(body), 'body er endret')
        const url = new URL(kall.url, 'http://x')
        assert.equal(url.pathname, '/api/vedlegg')
        assert.equal(url.searchParams.get('kilde'), 'utvidet-omstillingsstoenad-ui')
        assert.equal(url.searchParams.get('dokumenttype'), 'UTDANNING')
        assert.equal(kall.headers.authorization, 'Bearer tokenx-token')
        assert.equal(kall.headers['content-type'], `multipart/form-data; boundary=${GRENSE}`)
        assert.equal(kall.headers['content-length'], String(body.length))
        assert.equal(kall.headers['transfer-encoding'], undefined)
        assert.equal(kall.headers.cookie, undefined)
        assert.equal(kall.headers['x-annen-header'], undefined)
        assert.deepEqual(tokentjenester.kall, [
            'valider:idporten-token',
            'obo:idporten-token:dev-gcp:etterlatte:innsendt-soeknad',
        ])
    })

    test('strømmer en fil på grensen', async () => {
        const innhold = Buffer.alloc(MAKS_OPPLASTING_BYTES - multipart(Buffer.alloc(0)).length, 7)
        const body = multipart(innhold)
        assert.equal(body.length, MAKS_OPPLASTING_BYTES)

        const svar = await send(appPort, gyldigeHeaders(body), body)

        assert.equal(svar.status, 201)
        assert.ok(mottatt[0].body.equals(body))
    })

    for (const [status, kode] of [
        [400, 'VIRUS'],
        [400, 'FILTYPE'],
        [413, 'FOR_STOR'],
        [422, 'VEDLEGG_IKKE_STOETTET'],
    ] as const) {
        test(`videreformidler ${status} med kode ${kode}`, async () => {
            upstreamSvar = (_req, res) => {
                res.writeHead(status, { 'content-type': 'application/json' })
                res.end(JSON.stringify({ kode }))
            }
            const body = multipart(Buffer.from('X5O!P%@AP'))

            const svar = await send(appPort, gyldigeHeaders(body), body)

            assert.equal(svar.status, status)
            assert.deepEqual(JSON.parse(svar.body), { kode })
        })
    }

    for (const status of [404, 409, 503]) {
        test(`videreformidler ${status} uten innhold`, async () => {
            upstreamSvar = (_req, res) => {
                res.writeHead(status)
                res.end()
            }
            const body = multipart(Buffer.from('%PDF'))

            const svar = await send(appPort, gyldigeHeaders(body), body)

            assert.equal(svar.status, status)
            assert.equal(svar.body, '')
        })
    }

    test('gjenbruker klientforbindelsen når innsendt-soeknad svarer tidlig', { timeout: 2_000 }, async (t) => {
        svarFoerBody = (res) => {
            res.writeHead(404)
            res.end()
        }
        const body = multipart(Buffer.alloc(5 * 1024 * 1024, 1))
        const agent = new http.Agent({ keepAlive: true, maxSockets: 1 })
        t.after(() => agent.destroy())
        const sti = '/soknad/api/api/vedlegg?dokumenttype=UTDANNING'

        const svar = await send(appPort, gyldigeHeaders(body), body, sti, agent)

        // innsendt-soeknad lukker forbindelsen, så det er et kappløp om vi rekker å lese 404 før skrivingen feiler.
        assert.ok([404, 502].includes(svar.status), `uventet status ${svar.status}`)
        assert.equal(mottatt.length, 1)

        // Neste opplasting på samme keep-alive-forbindelse skal ikke vente på resten av forrige fil.
        svarFoerBody = undefined
        const liten = multipart(Buffer.from('%PDF'))
        const neste = await send(appPort, gyldigeHeaders(liten), liten, sti, agent)
        assert.equal(neste.status, 201)
        assert.ok(
            svar.forbindelse && neste.forbindelse === svar.forbindelse,
            'neste forespørsel brukte en ny forbindelse'
        )
    })

    test('strømmer før hele fila er lest og avbryter når klienten forsvinner', { timeout: 2_000 }, async (t) => {
        let upstreamLukket!: Promise<void>
        const upstreamStartet = new Promise<void>((resolve) => {
            vedUpstreamRequest = (req) => {
                upstreamLukket = new Promise((lukket) => req.on('close', () => lukket()))
                req.once('data', () => resolve())
            }
        })
        const socket = net.connect(appPort, 'localhost')
        t.after(() => socket.destroy())
        socket.on('error', () => {})
        socket.write(
            [
                'POST /soknad/api/api/vedlegg?dokumenttype=UTDANNING HTTP/1.1',
                'host: localhost',
                'authorization: Bearer idporten-token',
                `content-type: multipart/form-data; boundary=${GRENSE}`,
                'content-length: 100000',
                '',
                '--start-paa-fila',
            ].join('\r\n')
        )

        await upstreamStartet
        const loggetKlientbrudd = once(loggfanger, 'melding', { signal: t.signal })
        socket.destroy()
        await Promise.all([upstreamLukket, loggetKlientbrudd])

        assert.equal(mottatt.length, 0)
        assert.deepEqual(loggfanger.nivaaer, ['info'], loggfanger.meldinger.join('\n'))
        assert.match(loggfanger.meldinger[0], /avbrutt av klienten/)
    })

    test('svarer 413 med FOR_STOR uten å kalle innsendt-soeknad når content-length er over grensen', async () => {
        const svar = await sendBareHeadere(appPort, {
            authorization: 'Bearer idporten-token',
            'content-type': `multipart/form-data; boundary=${GRENSE}`,
            'content-length': String(MAKS_OPPLASTING_BYTES + 1),
        })

        assert.equal(svar.status, 413)
        assert.deepEqual(JSON.parse(svar.body), { kode: 'FOR_STOR' })
        assert.equal(mottatt.length, 0)
        assert.deepEqual(tokentjenester.kall, [])
    })

    test('svarer 415 når det ikke er multipart/form-data', async () => {
        const body = Buffer.from(JSON.stringify({ fil: 'x' }))
        const svar = await send(
            appPort,
            {
                authorization: 'Bearer idporten-token',
                'content-type': 'application/json',
                'content-length': String(body.length),
            },
            body
        )

        assert.equal(svar.status, 415)
        assert.equal(mottatt.length, 0)
        assert.deepEqual(tokentjenester.kall, [])
    })

    test('svarer 411 uten content-length', async () => {
        const svar = await send(
            appPort,
            { authorization: 'Bearer idporten-token', 'content-type': `multipart/form-data; boundary=${GRENSE}` },
            [Buffer.from('del 1'), Buffer.from('del 2')]
        )

        assert.equal(svar.status, 411)
        assert.equal(mottatt.length, 0)
    })

    test('svarer 401 uten token', async () => {
        const body = multipart(Buffer.from('%PDF'))
        const { authorization: _, ...uten } = gyldigeHeaders(body)

        const svar = await send(appPort, uten, body)

        assert.equal(svar.status, 401)
        assert.equal(mottatt.length, 0)
    })

    test('svarer 401 når ID-porten-tokenet er ugyldig, og logger ikke feilmeldingen', async () => {
        const body = multipart(Buffer.from('%PDF'))

        const svar = await send(appPort, { ...gyldigeHeaders(body), authorization: 'Bearer ugyldig' }, body)

        assert.equal(svar.status, 401)
        assert.equal(mottatt.length, 0)
    })

    test('svarer 502 når TokenX feiler', async () => {
        tokentjenester.requestTokenxOboToken = async () => ({ ok: false, error: new Error('tokendings nede') })
        const body = multipart(Buffer.from('%PDF'))

        const svar = await send(appPort, gyldigeHeaders(body), body)

        assert.equal(svar.status, 502)
        assert.equal(mottatt.length, 0)
    })

    test('svarer 502 uten å logge detaljer når autentiseringstjenesten kaster en feil', async () => {
        tokentjenester.validateIdportenToken = async () => {
            throw new Error(`feil ved validering for ${FNR}`)
        }
        const body = multipart(Buffer.from('%PDF'))

        const svar = await send(appPort, gyldigeHeaders(body), body)

        assert.equal(svar.status, 502)
        assert.equal(mottatt.length, 0)
    })

    test('svarer 504 når innsendt-soeknad ikke svarer i tide', async () => {
        timeoutMs = 200
        upstreamSvar = () => {}
        const body = multipart(Buffer.from('%PDF'))

        const svar = await send(appPort, gyldigeHeaders(body), body)

        assert.equal(svar.status, 504)
    })

    test('svarer 504 når innsendt-soeknad ikke fullfører svaret i tide', async () => {
        timeoutMs = 200
        upstreamSvar = (_req, res) => {
            res.writeHead(201, { 'content-type': 'application/json' })
            res.write('{')
        }
        const body = multipart(Buffer.from('%PDF'))

        const svar = await send(appPort, gyldigeHeaders(body), body)

        assert.equal(svar.status, 504)
    })

    test('svarer 502 når innsendt-soeknad lukker forbindelsen', async () => {
        upstreamSvar = (req) => req.socket.destroy()
        const body = multipart(Buffer.from('%PDF'))

        const svar = await send(appPort, gyldigeHeaders(body), body)

        assert.equal(svar.status, 502)
    })
})
