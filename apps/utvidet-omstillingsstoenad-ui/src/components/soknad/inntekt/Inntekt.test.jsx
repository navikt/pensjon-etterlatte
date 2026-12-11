import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import axe from 'axe-core'
import { useEffect, useState } from 'react'
import { I18nextProvider } from 'react-i18next'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { lagreKladd } from '../../../api/api'
import { SoknadProvider, useSoknadContext } from '../../../context/soknad/SoknadContext'
import { ActionTypes, tomSoeknad } from '../../../context/soknad/soknad'
import i18n from '../../../i18n'
import { mapSoeknad } from '../../../utils/mapSoeknad'
import { SoeknadStegRute } from '../SoeknadSteg'
import SoknadDialog from '../SoknadDialog'
import { InntektSteg } from './Inntekt'

vi.mock('../../../api/api', () => ({ lagreKladd: vi.fn(), slettSoeknad: vi.fn() }))
vi.mock('../../../hooks/useLanguage', () => ({ useLanguage: vi.fn() }))
vi.mock('../../../hooks/useAnalytics', () => ({
    LogEvents: {},
    useAnalytics: () => ({ logEvent: vi.fn() }),
}))

const Start = ({ inntekt }) => {
    const { state, dispatch } = useSoknadContext()
    const [klar, settKlar] = useState(false)
    const location = useLocation()
    useEffect(() => {
        dispatch({
            type: ActionTypes.OPPDATER_KLADD,
            payload: {
                ...tomSoeknad,
                harSamtykket: true,
                spraak: i18n.language,
                aktivtSteg: 'inntekt',
                skjema: {
                    situasjonenDinIDag: { nySivilstand: 'INGEN_AV_DELENE' },
                    utdanningOgTiltak: { aktivitet: 'INGEN' },
                    ...(inntekt ? { inntekt } : {}),
                },
            },
        })
        settKlar(true)
    }, [dispatch, inntekt])
    return (
        <>
            {klar && (
                <Routes>
                    <Route path="/skjema/steg" element={<SoknadDialog />}>
                        <Route path="inntekt" element={<InntektSteg />} />
                        {['utdanning-og-tiltak', 'dokumentasjon'].map((path) => (
                            <Route
                                key={path}
                                path={path}
                                element={
                                    <SoeknadStegRute>
                                        <p>skjema.underArbeid</p>
                                    </SoeknadStegRute>
                                }
                            />
                        ))}
                    </Route>
                </Routes>
            )}
            <output data-testid="status">{JSON.stringify({ path: location.pathname, state })}</output>
        </>
    )
}

const setup = (inntekt) =>
    render(
        <I18nextProvider i18n={i18n}>
            <MemoryRouter initialEntries={['/skjema/steg/inntekt']}>
                <SoknadProvider>
                    <Start inntekt={inntekt} />
                </SoknadProvider>
            </MemoryRouter>
        </I18nextProvider>
    )

const status = () => JSON.parse(screen.getByTestId('status').textContent)
const felt = (key) => screen.getByRole('textbox', { name: i18n.t(`kontrakt.${key}`) })
const fyll = (key, value) => fireEvent.change(felt(key), { target: { value } })
const svar = (key, value) =>
    fireEvent.click(
        within(screen.getByRole('radiogroup', { name: i18n.t(`kontrakt.${key}`) })).getByRole('radio', {
            name: i18n.t(`kontrakt.${value}`),
        })
    )
const neste = () => fireEvent.click(screen.getByRole('button', { name: i18n.t('knapp.neste') }))
const lagretInntekt = () => lagreKladd.mock.calls.at(-1)[0].skjema.inntekt
const grunn = (value) =>
    fireEvent.change(screen.getByRole('combobox', { name: i18n.t('kontrakt.grunnTilPaavirkelseAvInntekt') }), {
        target: { value },
    })
const paakrevdBeloep = (key) =>
    i18n.t('inntekt.feil.paakrevdBeloep', {
        felt: i18n.t(`kontrakt.${key}`).toLocaleLowerCase(i18n.language),
    })
const gyldig = {
    arbeidsinntekt: '250 000',
    naeringsinntekt: '0',
    inntektFraUtland: '0',
    andreInntekter: { valg: 'NEI' },
    noeSomKanPaavirkeInntekten: { valg: 'NEI' },
}

beforeEach(async () => {
    vi.clearAllMocks()
    vi.useFakeTimers({ toFake: ['Date'] })
    vi.setSystemTime(new Date(2026, 8, 30, 12))
    await i18n.changeLanguage('nb')
    lagreKladd.mockImplementation(async (state) => state)
})
afterEach(() => {
    cleanup()
    vi.useRealTimers()
})

describe('Inntektssteget', () => {
    it('viser ingress, påkrevde beløp med riktige standardverdier og ingen AFP', async () => {
        setup()
        const seksjon = screen.getByRole('region', { name: i18n.t('inntekt.innevaerendeAar.tittel') })
        expect(
            within(seksjon).getByRole('heading', { name: i18n.t('inntekt.innevaerendeAar.tittel'), level: 3 })
        ).toBeDefined()
        expect(within(seksjon).getByText(i18n.t('inntekt.ingress'))).toBeDefined()
        expect(within(seksjon).getAllByRole('textbox')).toHaveLength(3)
        expect(within(seksjon).getAllByRole('radiogroup')).toHaveLength(2)
        expect(felt('arbeidsinntekt').value).toBe('')
        expect(felt('naeringsinntekt').value).toBe('0')
        expect(felt('inntektFraUtland').value).toBe('0')
        for (const name of ['arbeidsinntekt', 'naeringsinntekt', 'inntektFraUtland']) {
            expect(felt(name).getAttribute('size')).toBe('25')
        }
        expect(
            within(seksjon).getByRole('textbox', {
                name: i18n.t('kontrakt.inntektFraUtland'),
                description: i18n.t('inntekt.utlandBeskrivelse'),
            })
        ).toBe(felt('inntektFraUtland'))
        expect(screen.queryByText(/AFP/)).toBeNull()
        expect(screen.queryByRole('textbox', { name: i18n.t('kontrakt.sumAndreInntekter') })).toBeNull()
        expect(screen.queryByRole('combobox')).toBeNull()
        neste()
        const feilmelding = paakrevdBeloep('arbeidsinntekt')
        expect(feilmelding).toBe(
            'Du må oppgi beløp for arbeidsinntekt og andre utbetalinger. Hvis du ikke har arbeidsinntekt og andre utbetalinger skriver du 0.'
        )
        expect(await screen.findByRole('link', { name: feilmelding })).toBeDefined()
        expect(await screen.findByRole('link', { name: i18n.t('inntekt.feil.andreInntekter') })).toBeDefined()
        expect(await screen.findByRole('link', { name: i18n.t('inntekt.feil.paavirkeInntekt') })).toBeDefined()
        await waitFor(() =>
            expect(document.activeElement).toBe(screen.getByRole('heading', { name: i18n.t('skjema.feil') }))
        )
        for (const link of screen.getAllByRole('link')) {
            const id = link.getAttribute('href')?.slice(1)
            if (link.getAttribute('href')?.startsWith('#')) expect(document.getElementById(id)).not.toBeNull()
        }
        expect(lagreKladd).not.toHaveBeenCalled()
    })

    describe('Inntekt neste år', () => {
        const nesteAar = {
            arbeidsinntektNesteAar: '300 000',
            naeringsinntektNesteAar: '10 000',
            inntektFraUtlandNesteAar: '20 000',
            andreInntekterNesteAar: { valg: 'NEI' },
            noeSomKanPaavirkeInntektenNesteAar: { valg: 'NEI' },
        }
        const seksjon = () => within(screen.getByRole('region', { name: i18n.t('inntekt.nesteAar.tittel') }))
        const nesteFelt = (key) => seksjon().getByRole('textbox', { name: i18n.t(`kontrakt.${key}`) })
        const nesteSvar = (key, value) =>
            fireEvent.click(
                within(
                    seksjon().getByRole('radiogroup', {
                        name: i18n.t(
                            key === 'andreInntekter' ? 'inntekt.nesteAar.andreInntekter' : 'kontrakt.paavirkeInntekt'
                        ),
                    })
                ).getByRole('radio', { name: i18n.t(`kontrakt.${value}`) })
            )
        const nesteGrunn = (value) => fireEvent.change(seksjon().getByRole('combobox'), { target: { value } })

        beforeEach(() => {
            vi.setSystemTime(new Date(2026, 9, 1))
        })

        it.each([
            [new Date(2026, 8, 30, 23, 59, 59), false],
            [new Date(2026, 9, 1, 0, 0, 0), true],
            [new Date(2026, 11, 31, 23, 59, 59), true],
            [new Date(2027, 0, 1, 0, 0, 0), false],
            [new Date(2027, 8, 30), false],
            [new Date(2027, 9, 1), true],
        ])('viser neste år på %s: %s', (dato, synlig) => {
            vi.setSystemTime(dato)
            setup()
            expect(!!screen.queryByRole('region', { name: i18n.t('inntekt.nesteAar.tittel') })).toBe(synlig)
            if (synlig) {
                for (const key of ['arbeidsinntekt', 'naeringsinntekt', 'inntektFraUtland']) {
                    expect(nesteFelt(key).value).toBe('0')
                }
                expect(
                    seksjon().getByRole('textbox', {
                        name: i18n.t('kontrakt.inntektFraUtland'),
                        description: i18n.t('inntekt.utlandBeskrivelse'),
                    })
                ).toBe(nesteFelt('inntektFraUtland'))
            }
        })

        it('krever begge radiovalg og alle beløp før Neste', async () => {
            setup({
                ...gyldig,
                arbeidsinntektNesteAar: '',
                naeringsinntektNesteAar: '',
                inntektFraUtlandNesteAar: '',
            })
            neste()
            await screen.findByRole('heading', { name: i18n.t('skjema.feil') })
            const hrefs = screen.getAllByRole('link').map((link) => link.getAttribute('href'))
            for (const id of [
                'arbeidsinntektNesteAar',
                'naeringsinntektNesteAar',
                'inntektFraUtlandNesteAar',
                'andreInntekterNesteAar.valg',
                'noeSomKanPaavirkeInntektenNesteAar.valg',
            ]) {
                expect(hrefs).toContain(`#${id}`)
                expect(document.getElementById(id)).not.toBeNull()
            }
            expect(lagreKladd).not.toHaveBeenCalled()
        })

        it.each(['arbeidsinntekt', 'naeringsinntekt', 'inntektFraUtland'])(
            'avviser ugyldig %s neste år',
            async (key) => {
                setup({ ...gyldig, ...nesteAar })
                fireEvent.change(nesteFelt(key), { target: { value: '-1' } })
                neste()
                const link = await screen.findByRole('link', { name: i18n.t('inntekt.feil.beloep') })
                expect(link.getAttribute('href')).toBe(`#${key}NesteAar`)
                expect(lagreKladd).not.toHaveBeenCalled()
            }
        )

        it('lagrer årene uavhengig og henter begge fra kladd ved tilbakekomst', async () => {
            setup({ ...gyldig, ...nesteAar })
            fireEvent.change(nesteFelt('arbeidsinntekt'), { target: { value: '400000' } })
            expect(nesteFelt('arbeidsinntekt').value).toBe('400 000')
            neste()
            await waitFor(() => expect(status().path).toBe('/skjema/steg/dokumentasjon'))
            expect(lagretInntekt()).toEqual({
                ...gyldig,
                arbeidsinntekt: '250000',
                ...nesteAar,
                arbeidsinntektNesteAar: '400000',
                naeringsinntektNesteAar: '10000',
                inntektFraUtlandNesteAar: '20000',
            })
            fireEvent.click(screen.getByRole('button', { name: i18n.t('knapp.tilbake') }))
            await screen.findByRole('region', { name: i18n.t('inntekt.nesteAar.tittel') })
            expect(nesteFelt('arbeidsinntekt').value).toBe('400000')
            const innevaerende = within(screen.getByRole('region', { name: i18n.t('inntekt.innevaerendeAar.tittel') }))
            expect(innevaerende.getByRole('textbox', { name: i18n.t('kontrakt.arbeidsinntekt') }).value).toBe('250000')
        })

        it('krever oppfølgingssvar ved Ja og lagrer dem', async () => {
            setup({ ...gyldig, ...nesteAar })
            nesteSvar('andreInntekter', 'JA')
            nesteSvar('paavirkeInntekt', 'JA')
            neste()
            await screen.findByRole('heading', { name: i18n.t('skjema.feil') })
            const hrefs = screen.getAllByRole('link').map((link) => link.getAttribute('href'))
            expect(hrefs).toContain('#andreInntekterNesteAar.inntekt')
            expect(hrefs).toContain('#andreInntekterNesteAar.beskrivelse')
            expect(hrefs).toContain('#noeSomKanPaavirkeInntektenNesteAar.grunnTilPaavirkelseAvInntekt')
            nesteGrunn('ANNEN_GRUNN')
            neste()
            await waitFor(() =>
                expect(screen.getAllByRole('link').map((link) => link.getAttribute('href'))).toContain(
                    '#noeSomKanPaavirkeInntektenNesteAar.beskrivelse'
                )
            )
            fireEvent.change(nesteFelt('sumAndreInntekter'), { target: { value: '12000' } })
            fireEvent.change(nesteFelt('andreInntekterBeskrivelse'), { target: { value: 'Utleie neste år' } })
            fireEvent.change(nesteFelt('endringBeskrivelse'), { target: { value: 'Ny jobb neste år' } })
            neste()
            await waitFor(() => expect(lagreKladd).toHaveBeenCalledTimes(1))
            expect(lagretInntekt().andreInntekterNesteAar).toEqual({
                valg: 'JA',
                inntekt: '12000',
                beskrivelse: 'Utleie neste år',
            })
            expect(lagretInntekt().noeSomKanPaavirkeInntektenNesteAar).toEqual({
                valg: 'JA',
                grunnTilPaavirkelseAvInntekt: 'ANNEN_GRUNN',
                beskrivelse: 'Ny jobb neste år',
            })
            expect(lagretInntekt().andreInntekter).toEqual({ valg: 'NEI' })
        })

        it.each([' ', 'a'.repeat(1001)])('avviser ugyldige beskrivelser neste år', async (beskrivelse) => {
            setup({
                ...gyldig,
                ...nesteAar,
                andreInntekterNesteAar: { valg: 'JA', inntekt: '0', beskrivelse },
                noeSomKanPaavirkeInntektenNesteAar: {
                    valg: 'JA',
                    grunnTilPaavirkelseAvInntekt: 'ANNEN_GRUNN',
                    beskrivelse,
                },
            })
            neste()
            await screen.findByRole('heading', { name: i18n.t('skjema.feil') })
            const hrefs = screen.getAllByRole('link').map((link) => link.getAttribute('href'))
            expect(hrefs).toContain('#andreInntekterNesteAar.beskrivelse')
            expect(hrefs).toContain('#noeSomKanPaavirkeInntektenNesteAar.beskrivelse')
            expect(lagreKladd).not.toHaveBeenCalled()
        })

        it.each(['NEI', 'VET_IKKE'])('fjerner skjulte oppfølgingssvar neste år ved %s', async (valg) => {
            setup({
                ...gyldig,
                ...nesteAar,
                andreInntekterNesteAar: { valg: 'JA', inntekt: '1000', beskrivelse: 'Utleie' },
                noeSomKanPaavirkeInntektenNesteAar: {
                    valg: 'JA',
                    grunnTilPaavirkelseAvInntekt: 'ANNEN_GRUNN',
                    beskrivelse: 'Gammelt svar',
                },
            })
            nesteSvar('andreInntekter', valg)
            nesteSvar('paavirkeInntekt', valg)
            nesteSvar('andreInntekter', 'JA')
            expect(nesteFelt('sumAndreInntekter').value).toBe('')
            expect(nesteFelt('andreInntekterBeskrivelse').value).toBe('')
            nesteSvar('andreInntekter', valg)
            nesteSvar('paavirkeInntekt', 'JA')
            expect(seksjon().getByRole('combobox').value).toBe('')
            nesteGrunn('ANNEN_GRUNN')
            expect(nesteFelt('endringBeskrivelse').value).toBe('')
            nesteSvar('paavirkeInntekt', valg)
            neste()
            await waitFor(() => expect(lagreKladd).toHaveBeenCalledTimes(1))
            expect(lagretInntekt().andreInntekterNesteAar).toEqual({ valg })
            expect(lagretInntekt().noeSomKanPaavirkeInntektenNesteAar).toEqual({ valg })
        })

        it('fjerner beskrivelse når grunnen neste år endres', async () => {
            setup({
                ...gyldig,
                ...nesteAar,
                noeSomKanPaavirkeInntektenNesteAar: {
                    valg: 'JA',
                    grunnTilPaavirkelseAvInntekt: 'ANNEN_GRUNN',
                    beskrivelse: 'Gammelt svar',
                },
            })
            nesteGrunn('BYTTE_AV_JOBB')
            nesteGrunn('ANNEN_GRUNN')
            expect(nesteFelt('endringBeskrivelse').value).toBe('')
            nesteGrunn('BYTTE_AV_JOBB')
            neste()
            await waitFor(() => expect(lagreKladd).toHaveBeenCalledTimes(1))
            expect(lagretInntekt().noeSomKanPaavirkeInntektenNesteAar).toEqual({
                valg: 'JA',
                grunnTilPaavirkelseAvInntekt: 'BYTTE_AV_JOBB',
            })
        })

        it('kan lagre ufullstendige svar neste år med Forrige', async () => {
            setup()
            nesteSvar('andreInntekter', 'JA')
            fireEvent.click(screen.getByRole('button', { name: i18n.t('knapp.tilbake') }))
            await waitFor(() => expect(lagreKladd).toHaveBeenCalledTimes(1))
            expect(lagretInntekt().arbeidsinntektNesteAar).toBe('0')
            expect(lagretInntekt().andreInntekterNesteAar).toEqual({ valg: 'JA' })
        })

        it('validerer og lagrer ikke gamle neste-årsverdier utenfor perioden', async () => {
            vi.setSystemTime(new Date(2027, 0, 1))
            setup({ ...gyldig, ...nesteAar, arbeidsinntektNesteAar: '-1' })
            neste()
            await waitFor(() => expect(lagreKladd).toHaveBeenCalledTimes(1))
            expect(lagretInntekt()).toEqual({ ...gyldig, arbeidsinntekt: '250000' })
        })

        it.each(['nb', 'nn', 'en'])('viser tekster og tilgjengelige felt for neste år på %s', async (spraak) => {
            await i18n.changeLanguage(spraak)
            const { container } = setup({ ...gyldig, ...nesteAar })
            expect(seksjon().getByText(i18n.t('inntekt.nesteAar.ingress'))).toBeDefined()
            nesteSvar('andreInntekter', 'JA')
            nesteSvar('paavirkeInntekt', 'JA')
            nesteGrunn('ANNEN_GRUNN')
            for (const button of seksjon().getAllByRole('button', { expanded: false })) fireEvent.click(button)
            const ids = Array.from(container.querySelectorAll('[id]'), (element) => element.id)
            expect(new Set(ids).size).toBe(ids.length)
            const result = await axe.run(container, {
                rules: { region: { enabled: false }, 'color-contrast': { enabled: false } },
            })
            expect(result.violations).toEqual([])
        })
    })

    it.each(['', ' ', '-1', '1.5', '1,5', 'abc', '1e3'])('avviser ugyldig arbeidsinntekt «%s»', async (value) => {
        setup(gyldig)
        fyll('arbeidsinntekt', value)
        neste()
        const melding = value === '' ? paakrevdBeloep('arbeidsinntekt') : i18n.t('inntekt.feil.beloep')
        expect((await screen.findByRole('link', { name: melding })).getAttribute('href')).toBe('#arbeidsinntekt')
        expect(felt('arbeidsinntekt').value).toBe(value)
        expect(lagreKladd).not.toHaveBeenCalled()
    })

    it.each(['naeringsinntekt', 'inntektFraUtland', 'sumAndreInntekter'])(
        'validerer også beløpet for %s',
        async (key) => {
            setup({ ...gyldig, andreInntekter: { valg: 'JA', inntekt: '100', beskrivelse: 'Utleie' } })
            fyll(key, '-1')
            neste()
            const link = await screen.findByRole('link', { name: i18n.t('inntekt.feil.beloep') })
            expect(link.getAttribute('href')).toBe(`#${key === 'sumAndreInntekter' ? 'andreInntekter.inntekt' : key}`)
            expect(lagreKladd).not.toHaveBeenCalled()
        }
    )

    it('formaterer beløp med tusenskille mens brukeren skriver', () => {
        setup(gyldig)
        fyll('arbeidsinntekt', '100000')
        expect(felt('arbeidsinntekt').value).toBe('100 000')
    })

    it('fjerner ledende nuller mens brukeren skriver', () => {
        setup(gyldig)
        fyll('inntektFraUtland', '050')
        expect(felt('inntektFraUtland').value).toBe('50')
    })

    it('godtar null og mellomrom, lagrer svar og mapper uten AFP eller mellomrom', async () => {
        setup()
        fyll('arbeidsinntekt', '0')
        fyll('naeringsinntekt', '12 345')
        fyll('inntektFraUtland', '6\u00a0789')
        svar('andreInntekter', 'JA')
        fyll('sumAndreInntekter', '1 000')
        fyll('andreInntekterBeskrivelse', 'Utleie')
        svar('paavirkeInntekt', 'VET_IKKE')
        neste()
        await waitFor(() => expect(status().path).toBe('/skjema/steg/dokumentasjon'))
        expect(lagretInntekt()).toEqual({
            arbeidsinntekt: '0',
            naeringsinntekt: '12345',
            inntektFraUtland: '6789',
            andreInntekter: { valg: 'JA', inntekt: '1000', beskrivelse: 'Utleie' },
            noeSomKanPaavirkeInntekten: { valg: 'VET_IKKE' },
        })
        expect(status().state.skjema.inntekt).toEqual(lagretInntekt())
        const kontrakt = mapSoeknad(
            status().state,
            { fornavn: 'Ola', etternavn: 'Nordmann', foedselsnummer: '123' },
            'test',
            (key) => i18n.t(key)
        )
        expect(kontrakt.inntekt.afpInntekt).toBeNull()
        expect(kontrakt.inntekt.naeringsinntekt.inntekt.svar.innhold).toBe('12345')
        expect(kontrakt.inntekt.andreInntekter.inntekt.svar.innhold).toBe('1000')
        fireEvent.click(screen.getByRole('button', { name: i18n.t('knapp.tilbake') }))
        await screen.findByRole('textbox', { name: i18n.t('kontrakt.arbeidsinntekt') })
        expect(felt('naeringsinntekt').value).toBe('12345')
        expect(felt('sumAndreInntekter').value).toBe('1000')
    })

    it('krever beløp og beskrivelse bare når andre inntekter er Ja', async () => {
        setup(gyldig)
        svar('andreInntekter', 'JA')
        neste()
        expect(await screen.findByRole('link', { name: i18n.t('inntekt.feil.andreBeskrivelse') })).toBeDefined()
        expect(
            await screen.findByRole('link', {
                name: paakrevdBeloep('sumAndreInntekter'),
            })
        ).toBeDefined()
        svar('andreInntekter', 'NEI')
        neste()
        await waitFor(() => expect(lagreKladd).toHaveBeenCalledTimes(1))
        expect(lagretInntekt().andreInntekter).toEqual({ valg: 'NEI' })
    })

    it('krever grunn ved Ja og beskrivelse bare for annen grunn', async () => {
        setup(gyldig)
        svar('paavirkeInntekt', 'JA')
        neste()
        expect(await screen.findByRole('link', { name: i18n.t('inntekt.feil.grunn') })).toBeDefined()
        grunn('ANNEN_GRUNN')
        neste()
        expect(await screen.findByRole('link', { name: i18n.t('inntekt.feil.endringBeskrivelse') })).toBeDefined()
        fyll('endringBeskrivelse', 'Ny arbeidssituasjon')
        grunn('BYTTE_AV_JOBB')
        expect(screen.queryByRole('textbox', { name: i18n.t('kontrakt.endringBeskrivelse') })).toBeNull()
        neste()
        await waitFor(() => expect(lagreKladd).toHaveBeenCalledTimes(1))
        expect(lagretInntekt().noeSomKanPaavirkeInntekten).toEqual({
            valg: 'JA',
            grunnTilPaavirkelseAvInntekt: 'BYTTE_AV_JOBB',
        })
    })

    it.each(['NEI', 'VET_IKKE'])('fjerner oppfølgingsfelt fra lagret state ved %s', async (valg) => {
        setup({
            ...gyldig,
            andreInntekter: { valg: 'JA', inntekt: '1 000', beskrivelse: 'Utleie' },
            noeSomKanPaavirkeInntekten: {
                valg: 'JA',
                grunnTilPaavirkelseAvInntekt: 'ANNEN_GRUNN',
                beskrivelse: 'Gammelt svar',
            },
        })
        svar('andreInntekter', valg)
        svar('paavirkeInntekt', valg)
        expect(screen.queryByRole('textbox', { name: i18n.t('kontrakt.sumAndreInntekter') })).toBeNull()
        expect(screen.queryByRole('combobox')).toBeNull()
        neste()
        await waitFor(() => expect(lagreKladd).toHaveBeenCalledTimes(1))
        expect(lagretInntekt().andreInntekter).toEqual({ valg })
        expect(lagretInntekt().noeSomKanPaavirkeInntekten).toEqual({ valg })
        expect(status().state.skjema.inntekt).toEqual(lagretInntekt())
    })

    it('henter ikke tilbake slettede svar når oppfølgingsfelt vises igjen', () => {
        setup({
            ...gyldig,
            andreInntekter: { valg: 'JA', inntekt: '1000', beskrivelse: 'Utleie' },
            noeSomKanPaavirkeInntekten: {
                valg: 'JA',
                grunnTilPaavirkelseAvInntekt: 'ANNEN_GRUNN',
                beskrivelse: 'Gammelt svar',
            },
        })
        svar('andreInntekter', 'NEI')
        svar('andreInntekter', 'JA')
        expect(felt('sumAndreInntekter').value).toBe('')
        expect(felt('andreInntekterBeskrivelse').value).toBe('')
        grunn('BYTTE_AV_JOBB')
        grunn('ANNEN_GRUNN')
        expect(felt('endringBeskrivelse').value).toBe('')
        svar('paavirkeInntekt', 'VET_IKKE')
        svar('paavirkeInntekt', 'JA')
        expect(screen.getByRole('combobox').value).toBe('')
    })

    it('lar brukeren lagre et ufullstendig steg med Forrige', async () => {
        setup()
        fireEvent.click(screen.getByRole('button', { name: i18n.t('knapp.tilbake') }))
        await waitFor(() => expect(status().path).toBe('/skjema/steg/utdanning-og-tiltak'))
        expect(lagretInntekt().arbeidsinntekt).toBe('')
        expect(lagretInntekt().naeringsinntekt).toBe('0')
        expect(lagretInntekt().inntektFraUtland).toBe('0')
    })

    it.each([' ', 'a'.repeat(1001)])('avviser tom eller for lang beskrivelse', async (beskrivelse) => {
        setup({
            ...gyldig,
            andreInntekter: { valg: 'JA', inntekt: '0', beskrivelse },
            noeSomKanPaavirkeInntekten: {
                valg: 'JA',
                grunnTilPaavirkelseAvInntekt: 'ANNEN_GRUNN',
                beskrivelse,
            },
        })
        neste()
        await screen.findByRole('heading', { name: i18n.t('skjema.feil') })
        const ids = screen.getAllByRole('link').map((link) => link.getAttribute('href'))
        expect(ids).toContain('#andreInntekter.beskrivelse')
        expect(ids).toContain('#noeSomKanPaavirkeInntekten.beskrivelse')
        expect(lagreKladd).not.toHaveBeenCalled()
    })

    it.each(['nb', 'nn', 'en'])('viser inntektstekster og ReadMore på %s', async (spraak) => {
        await i18n.changeLanguage(spraak)
        setup()
        expect(screen.getByText(i18n.t('inntekt.ingress'))).toBeDefined()
        expect(felt('arbeidsinntekt')).toBeDefined()
        const readMoreKeys = [
            'arbeidsinntekterDuSkalFylleUt.tittel',
            'naeringsinntekterDuSkalFylleUt.label',
            'inntekterFraUtlandDuSkalFylleUt.label',
        ]
        for (const key of readMoreKeys) {
            const tekst = i18n.t(`inntektenDin.felles.${key}`)
            expect(tekst).not.toBe(`inntektenDin.felles.${key}`)
            fireEvent.click(screen.getByRole('button', { name: tekst }))
        }
        expect(
            screen.getAllByText(i18n.t('inntektenDin.felles.arbeidsinntekterDuSkalFylleUt.innhold.arbeidsinntekter.l1'))
                .length
        ).toBe(2)
        expect(
            screen
                .getAllByRole('listitem')
                .filter(
                    (item) =>
                        item.textContent === i18n.t('inntektenDin.felles.naeringsinntekterDuSkalFylleUt.innhold.l1')
                )
        ).toHaveLength(2)
    })

    it.each(['nb', 'nn', 'en'])('viser oppdaterte tegntellere i begge beskrivelsesfeltene på %s', async (spraak) => {
        await i18n.changeLanguage(spraak)
        setup(gyldig)
        svar('andreInntekter', 'JA')
        svar('paavirkeInntekt', 'JA')
        grunn('ANNEN_GRUNN')
        expect(screen.getAllByText(`1000 ${i18n.t('inntekt.counterLeft')}`).length).toBe(2)
        fyll('andreInntekterBeskrivelse', 'Utleie')
        expect(screen.getByText(`994 ${i18n.t('inntekt.counterLeft')}`)).toBeDefined()
        fyll('endringBeskrivelse', 'a'.repeat(1000))
        expect(screen.getAllByText(`0 ${i18n.t('inntekt.counterLeft')}`).length).toBeGreaterThan(0)
        for (const key of ['andreInntekterBeskrivelse', 'endringBeskrivelse']) {
            fyll(key, 'a'.repeat(1001))
        }
        expect(screen.getAllByText(`1 ${i18n.t('inntekt.counterTooMuch')}`).length).toBeGreaterThanOrEqual(2)
    })

    it('har ingen automatiske axe-feil med åpne oppfølgingsfelt, ReadMore og valideringsfeil', async () => {
        const { container } = setup()
        svar('andreInntekter', 'JA')
        svar('paavirkeInntekt', 'JA')
        grunn('ANNEN_GRUNN')
        for (const button of screen.getAllByRole('button', { expanded: false })) {
            fireEvent.click(button)
        }
        neste()
        await screen.findByRole('heading', { name: i18n.t('skjema.feil') })
        const result = await axe.run(container, {
            rules: { region: { enabled: false }, 'color-contrast': { enabled: false } },
        })
        expect(result.violations).toEqual([])
    })
})
