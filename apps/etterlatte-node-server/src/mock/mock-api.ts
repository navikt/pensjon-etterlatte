import { randomUUID } from 'node:crypto'
import parser from 'body-parser'
import express, { type NextFunction, type Request, type Response } from 'express'
import NodeCache from 'node-cache'
import config from '../config'
import { FeatureToggleStatus } from '../routers/unleashRouter'
import { MAKS_OPPLASTING_BYTES } from '../routers/vedleggOpplasting'
import mockLand from './landMock'
import { STOR_SNERK } from './mock-user'
import mockValutaer from './valutaMock'

const cache = new NodeCache()
const dokumenttyper = ['UTDANNING', 'ARBEIDSRETTET_TILTAK', 'ANNET']

interface MockVedlegg {
    id: string
    filnavn: string
    dokumenttype: string
    stoerrelse: number
    antallSider: number
}

const vedlegg = new Map<string, MockVedlegg>()

export const mockApi = (app: any) => {
    const innloggetBruker = STOR_SNERK
    const vedleggSti = `${config.app.basePath}/api/api/vedlegg`

    app.use(parser.json())
    app.use((req: Request, res: Response, next: NextFunction) => {
        res.setHeader('Access-Control-Allow-Origin', 'http://localhost:5173')
        res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS, PUT, PATCH, DELETE')
        res.setHeader('Access-Control-Allow-Headers', 'Origin, X-Requested-With, Content-Type, Accept')
        res.setHeader('Access-Control-Allow-Credentials', 'true')

        next()
    })

    app.get(`${config.app.basePath}/api/person/innlogget`, (req: Request, res: Response) =>
        setTimeout(() => res.json(innloggetBruker), 1000)
    )

    app.get(`${config.app.basePath}/api/api/sak/oms/har-loepende-sak`, (req: Request, res: Response) => {
        const harOMSSak = {
            harOMSSak: true,
        }

        res.send(harOMSSak)
    })

    app.get(`${config.app.basePath}/api/api/sak/oms/har_sak`, (req: Request, res: Response) => {
        const harOMSSak = {
            harOMSSak: true,
        }

        res.send(harOMSSak)
    })

    app.post(`${config.app.basePath}/api/api/soeknad`, (req: Request, res: Response) => {
        const id = cache.get('id')

        if (id) return id

        const newID = Math.floor(Math.random() * 100)
        cache.set('id', newID)
        cache.del(innloggetBruker.foedselsnummer)

        setTimeout(() => {
            res.sendStatus(200)
        }, 1000)
    })

    app.get(`${config.app.basePath}/api/api/kladd`, (req: Request, res: Response) => {
        const soeknad = cache.get(innloggetBruker.foedselsnummer)

        if (!soeknad) res.sendStatus(404)
        else res.json({ payload: soeknad })
    })

    app.post(`${config.app.basePath}/api/api/kladd`, (req: Request, res: Response) => {
        const soeknad = JSON.stringify(req.body)

        cache.set(innloggetBruker.foedselsnummer, soeknad)

        res.sendStatus(200)
    })

    app.delete(`${config.app.basePath}/api/api/kladd`, (req: Request, res: Response) => {
        cache.del(innloggetBruker.foedselsnummer)
        vedlegg.clear()

        res.sendStatus(200)
    })

    // Vedlegg i minnet. Filnavn med «virus» gir VIRUS, og «kryptert» gir KRYPTERT_PDF.
    app.post(vedleggSti, async (req: Request, res: Response) => {
        if (Number(req.headers['content-length']) > MAKS_OPPLASTING_BYTES) {
            res.status(413).json({ kode: 'FOR_STOR' })
            return
        }
        const deler: Buffer[] = []
        for await (const del of req) deler.push(del)
        const innhold = Buffer.concat(deler)
        const filnavn = /filename="([^"]*)"/.exec(innhold.toString('utf8'))?.[1] ?? 'fil'
        const dokumenttype = String(req.query.dokumenttype)

        await new Promise((resolve) => setTimeout(resolve, 1000))

        if (!dokumenttyper.includes(dokumenttype)) res.sendStatus(400)
        else if (/virus/i.test(filnavn)) res.status(400).json({ kode: 'VIRUS' })
        else if (/kryptert/i.test(filnavn)) res.status(400).json({ kode: 'KRYPTERT_PDF' })
        else if (vedlegg.size >= 10) res.status(400).json({ kode: 'FOR_MANGE' })
        else {
            const nytt: MockVedlegg = {
                id: randomUUID(),
                filnavn,
                dokumenttype,
                stoerrelse: innhold.length,
                antallSider: 1,
            }
            vedlegg.set(nytt.id, nytt)
            res.status(201).json(nytt)
        }
    })

    app.get(vedleggSti, (_req: Request, res: Response) => {
        res.json([...vedlegg.values()])
    })

    app.delete(`${vedleggSti}/:id`, (req: Request, res: Response) => {
        res.sendStatus(vedlegg.delete(String(req.params.id)) ? 204 : 404)
    })

    app.post(`${config.app.basePath}/api/feature`, express.json(), (req: Request, res: Response) => {
        res.send([
            {
                name: 'oms-soeknad-nytt-inntekt-steg',
                status: FeatureToggleStatus.PAA,
            },
        ])
    })

    app.get(`${config.app.basePath}/api/kodeverk/alleland`, (req: Request, res: Response) => {
        return res.json(mockLand)
    })

    app.get(`${config.app.basePath}/api/kodeverk/valutaer`, (req: Request, res: Response) => {
        return res.json(mockValutaer)
    })

    app.get(`${config.app.basePath}/session`, async (req: Request, res: Response) => {
        const date = new Date()
        date.setHours(date.getHours() + 1)
        res.send(`${date.getTime()}`)
    })

    app.get(`${config.app.basePath}/logout`, async (req: any, res: any) => {
        res.sendStatus(200)
    })
}
