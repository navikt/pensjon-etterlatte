import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from '../../App'
import { hentFeatureToggles, lagreKladd } from '../../api/api'
import {
    FeatureToggleNavn,
    FeatureToggleStatus,
    ProvideFeatureToggleContext,
} from '../../context/featureToggle/FeatureToggleContext'
import { tomSoeknad } from '../../context/soknad/soknad'
import useInnloggetBruker from '../../hooks/useInnloggetBruker'
import useSoeknad from '../../hooks/useSoeknad'
import { steg } from '../../typer/steg'

const stegMock = vi.hoisted(() => ({ steg: undefined }))
vi.mock('../../typer/steg', async (importOriginal) => {
    const original = await importOriginal()
    return {
        ...original,
        get steg() {
            return stegMock.steg ?? original.steg
        },
    }
})

let state = { ...tomSoeknad, harSamtykket: true }
vi.mock('../../api/api', () => ({
    hentHarOmsSak: vi.fn().mockResolvedValue({ harOMSSak: true }),
    hentFeatureToggles: vi.fn(),
    lagreKladd: vi.fn(async (soeknad) => soeknad),
    loggFunc: vi.fn(async () => 200),
    sendSoeknad: vi.fn(),
}))
vi.mock('../../context/bruker/BrukerContext', () => ({
    useBrukerContext: () => ({ state: { foedselsnummer: '12345678910' } }),
}))
vi.mock('../../context/soknad/SoknadContext', () => ({
    useSoknadContext: () => ({ state, dispatch: vi.fn() }),
}))
vi.mock('../../hooks/useInnloggetBruker', () => ({ default: vi.fn() }))
vi.mock('../../hooks/useSoeknad', () => ({ default: vi.fn(() => false) }))
vi.mock('../../hooks/useLanguage', () => ({ useLanguage: vi.fn() }))
vi.mock('../../hooks/useAnalytics', () => ({
    LogEvents: {},
    useAnalytics: () => ({ logEvent: vi.fn() }),
}))
vi.mock('react-i18next', async () => ({
    ...(await vi.importActual('react-i18next')),
    useTranslation: () => ({
        t: (key, data) => (key === 'skjema.steg' ? `Steg ${data.aktivt} av ${data.antall}` : key),
        i18n: { language: 'nb' },
    }),
}))

const Location = () => <output data-testid="path">{useLocation().pathname}</output>
const setup = (path, medFeatureToggles = false) =>
    render(
        <MemoryRouter initialEntries={[path]}>
            {medFeatureToggles ? (
                <ProvideFeatureToggleContext>
                    <App />
                </ProvideFeatureToggleContext>
            ) : (
                <App />
            )}
            <Location />
        </MemoryRouter>
    )

beforeEach(() => {
    vi.useFakeTimers({ toFake: ['Date'] })
    vi.setSystemTime(new Date(2026, 8, 30, 12))
})

afterEach(() => {
    cleanup()
    vi.useRealTimers()
    vi.clearAllMocks()
    stegMock.steg = undefined
    state = { ...tomSoeknad, harSamtykket: true }
})

describe('Midlertidig stenging', () => {
    it.each(['/', '/skjema/steg/oppsummering'])('viser feilsiden på %s når bryteren er på', async (path) => {
        hentFeatureToggles.mockResolvedValueOnce([
            { name: FeatureToggleNavn.STENG_FORLENGET_OMS_SOEKNAD, status: FeatureToggleStatus.PAA },
        ])
        setup(path, true)

        expect(screen.queryByRole('button', { name: 'knapp.sendSoeknad' })).toBeNull()
        await screen.findByRole('heading', { name: 'Søknaden er midlertidig utilgjengelig', level: 1 })
        expect(useInnloggetBruker).not.toHaveBeenCalled()
        expect(useSoeknad).not.toHaveBeenCalled()
        expect(screen.queryByRole('button', { name: 'knapp.sendSoeknad' })).toBeNull()
    })

    it('viser oppsummeringen når bryteren er av', async () => {
        hentFeatureToggles.mockResolvedValueOnce([
            { name: FeatureToggleNavn.STENG_FORLENGET_OMS_SOEKNAD, status: FeatureToggleStatus.AV },
        ])
        setup('/skjema/steg/oppsummering', true)

        expect(screen.queryByRole('button', { name: 'knapp.sendSoeknad' })).toBeNull()
        expect(useInnloggetBruker).not.toHaveBeenCalled()
        expect(useSoeknad).not.toHaveBeenCalled()
        await screen.findByRole('button', { name: 'knapp.sendSoeknad' })
        expect(useInnloggetBruker).toHaveBeenCalled()
        expect(useSoeknad).toHaveBeenCalled()
    })

    it('lar søknaden være åpen hvis bryteren ikke kan hentes', async () => {
        hentFeatureToggles.mockRejectedValueOnce(new Error('Nettverksfeil'))
        setup('/skjema/steg/oppsummering', true)

        await screen.findByRole('button', { name: 'knapp.sendSoeknad' })
    })

    it('viser feilsiden på egen rute uten å laste søknaden', () => {
        setup('/system-utilgjengelig')

        const side = within(screen.getByRole('main'))
        expect(side.getByRole('heading', { name: 'Søknaden er midlertidig utilgjengelig', level: 1 })).toBeDefined()
        expect(
            side.getByRole('heading', { name: 'The application is temporarily unavailable', level: 2 })
        ).toBeDefined()
        expect(side.getByRole('link', { name: 'åpne søknaden på nytt' }).getAttribute('href')).toBe(
            import.meta.env.BASE_URL
        )
        expect(useSoeknad).not.toHaveBeenCalled()
    })
})

describe('Stegruter', () => {
    it.each(steg)('Viser $path og riktig fremdrift uten intro og kvittering', (side) => {
        setup(`/skjema/steg/${side.path}`)
        expect(screen.getByRole('heading', { name: side.label })).toBeDefined()
        expect(screen.getByText(`Steg ${steg.indexOf(side) + 1} av 5`)).toBeDefined()
        expect(!!screen.queryByText('knapp.sendSoeknad')).toBe(side.path === 'oppsummering')
    })

    it('lagrer og bytter ruteinnhold ved navigasjon frem og tilbake', async () => {
        setup('/skjema/steg/personopplysninger')
        fireEvent.click(screen.getByText('knapp.neste'))

        await screen.findByRole('heading', { name: 'skjema.situasjonenDin' })
        expect(screen.getByTestId('path').textContent).toBe('/skjema/steg/situasjonen-din')
        expect(screen.getByRole('radiogroup', { name: 'kontrakt.nySivilstand' })).toBeDefined()
        expect(screen.queryByText('personopplysninger.opplysningerFeil.tittel')).toBeNull()
        expect(lagreKladd).toHaveBeenLastCalledWith(expect.objectContaining({ aktivtSteg: 'situasjonen-din' }))

        fireEvent.click(screen.getByText('knapp.tilbake'))

        const heading = await screen.findByRole('heading', { name: 'skjema.personopplysninger' })
        expect(screen.getByTestId('path').textContent).toBe('/skjema/steg/personopplysninger')
        expect(screen.getByText('personopplysninger.opplysningerFeil.tittel')).toBeDefined()
        expect(screen.queryByRole('radiogroup', { name: 'kontrakt.nySivilstand' })).toBeNull()
        expect(lagreKladd).toHaveBeenLastCalledWith(expect.objectContaining({ aktivtSteg: 'personopplysninger' }))
        await waitFor(() => expect(document.activeElement).toBe(heading))
    })

    it('Gammel stegrute sender brukeren til lagret steg', async () => {
        state = { ...state, aktivtSteg: 'utdanning-og-tiltak' }
        setup('/skjema/steg')
        await screen.findByRole('heading', { name: 'skjema.utdanningOgTiltak' })
        expect(screen.getByTestId('path').textContent).toBe('/skjema/steg/utdanning-og-tiltak')
    })

    it.each([
        ['knapp.neste', 'situasjonen-din'],
        ['knapp.tilbake', 'personopplysninger'],
    ])('følger steglisten fra inntekt med %s etter at rekkefølgen endres', async (knapp, maal) => {
        const inntekt = steg.find((side) => side.path === 'inntekt')
        stegMock.steg = [steg[0], inntekt, ...steg.slice(1).filter((side) => side.path !== 'inntekt')]
        state = {
            ...state,
            skjema: {
                inntekt: {
                    arbeidsinntekt: '100',
                    naeringsinntekt: '0',
                    inntektFraUtland: '0',
                    andreInntekter: { valg: 'NEI' },
                    noeSomKanPaavirkeInntekten: { valg: 'NEI' },
                },
            },
        }
        setup('/skjema/steg/inntekt')
        fireEvent.click(screen.getByText(knapp))
        await waitFor(() => expect(screen.getByTestId('path').textContent).toBe(`/skjema/steg/${maal}`))
        expect(lagreKladd).toHaveBeenLastCalledWith(expect.objectContaining({ aktivtSteg: maal }))
    })

    it('Direktelenke uten samtykke sender brukeren til forsiden', async () => {
        state = { ...state, harSamtykket: false }
        setup('/skjema/steg/inntekt')

        await screen.findByRole('heading', { name: 'forside.tittel' })
        expect(screen.getByTestId('path').textContent).toBe('/')
    })

    it('viser inntektsskjemaet', () => {
        setup('/skjema/steg/inntekt')
        expect(screen.getByRole('textbox', { name: 'kontrakt.arbeidsinntekt' })).toBeDefined()
    })

    it('lagrer utdanning og tiltak og går videre til inntekt', async () => {
        setup('/skjema/steg/utdanning-og-tiltak')
        fireEvent.click(screen.getByRole('radio', { name: 'kontrakt.INGEN' }))
        fireEvent.click(screen.getByText('knapp.neste'))

        await screen.findByRole('heading', { name: 'skjema.inntekt' })
        expect(screen.getByRole('textbox', { name: 'kontrakt.arbeidsinntekt' })).toBeDefined()
        expect(lagreKladd).toHaveBeenLastCalledWith(
            expect.objectContaining({
                aktivtSteg: 'inntekt',
                skjema: { utdanningOgTiltak: { aktivitet: 'INGEN' } },
            })
        )
    })

    it('lar deg klikke bakover i stegindikatoren', async () => {
        setup('/skjema/steg/inntekt')
        const visAlleSteg = screen.queryByRole('button', { name: 'skjema.visAlleSteg' })
        if (visAlleSteg) fireEvent.click(visAlleSteg)

        fireEvent.click(within(screen.getByTestId('stegindikator')).getByText('skjema.situasjonenDin'))
        await waitFor(() => expect(screen.getByTestId('path').textContent).toBe('/skjema/steg/situasjonen-din'))
    })

    it('blokkerer klikk fremover i stegindikatoren før steget er nådd', () => {
        setup('/skjema/steg/situasjonen-din')
        const visAlleSteg = screen.queryByRole('button', { name: 'skjema.visAlleSteg' })
        if (visAlleSteg) fireEvent.click(visAlleSteg)

        fireEvent.click(within(screen.getByTestId('stegindikator')).getByText('skjema.inntekt'))
        expect(screen.getByTestId('path').textContent).toBe('/skjema/steg/situasjonen-din')
    })

    it('lar deg klikke fritt i stegindikatoren når oppsummering er nådd', () => {
        state = { ...state, aktivtSteg: 'oppsummering' }
        setup('/skjema/steg/oppsummering')
        const visAlleSteg = screen.queryByRole('button', { name: 'skjema.visAlleSteg' })
        if (visAlleSteg) fireEvent.click(visAlleSteg)

        fireEvent.click(within(screen.getByTestId('stegindikator')).getByText('skjema.situasjonenDin'))
        expect(screen.getByTestId('path').textContent).toBe('/skjema/steg/situasjonen-din')
    })

    it('viser oppsummering med send-knapp og uten neste-knapp', () => {
        setup('/skjema/steg/oppsummering')
        expect(screen.getByText('oppsummering.veileder')).toBeDefined()
        expect(screen.getByRole('button', { name: 'knapp.sendSoeknad' })).toBeDefined()
        expect(screen.queryByRole('button', { name: 'knapp.neste' })).toBeNull()
    })

    it('Ukjent steg viser feilsiden, ikke et tomt skjema', () => {
        setup('/skjema/steg/ukjent')
        expect(screen.getByText('sideIkkeFunnet.tittel')).toBeDefined()
    })
})
