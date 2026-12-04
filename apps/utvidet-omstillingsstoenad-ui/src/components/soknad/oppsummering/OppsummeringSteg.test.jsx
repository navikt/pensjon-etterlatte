import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import axe from 'axe-core'
import { useEffect, useState } from 'react'
import { I18nextProvider } from 'react-i18next'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { lagreKladd, sendSoeknad } from '../../../api/api'
import { SoknadProvider, useSoknadContext } from '../../../context/soknad/SoknadContext'
import { ActionTypes, tomSoeknad } from '../../../context/soknad/soknad'
import i18n from '../../../i18n'
import en from '../../../locales/en'
import nb from '../../../locales/nb'
import nn from '../../../locales/nn'
import SoknadDialog from '../SoknadDialog'
import SoknadKvittering from '../SoknadKvittering'
import { OppsummeringSteg } from './OppsummeringSteg'

const mocks = vi.hoisted(() => ({
    bruker: { fornavn: 'KALD', etternavn: 'FOLK', foedselsnummer: '24876696580' },
    logEvent: vi.fn(),
}))
vi.mock('../../../api/api', () => ({ lagreKladd: vi.fn(), sendSoeknad: vi.fn() }))
vi.mock('../../../context/bruker/BrukerContext', () => ({
    useBrukerContext: () => ({ state: mocks.bruker, dispatch: vi.fn() }),
}))
vi.mock('../../../hooks/useAnalytics', () => ({
    LogEvents: { SEND_SOKNAD: 'send soknad' },
    useAnalytics: () => ({ logEvent: mocks.logEvent }),
}))
vi.mock('../../../hooks/useLanguage', () => ({ useLanguage: vi.fn() }))

const kladd = {
    ...tomSoeknad,
    harSamtykket: true,
    spraak: 'nb',
    aktivtSteg: 'oppsummering',
    skjema: {
        situasjonenDinIDag: { nySivilstand: 'INGEN_AV_DELENE' },
        utdanningOgTiltak: { aktivitet: 'INGEN' },
        inntekt: {
            arbeidsinntekt: '250 000',
            naeringsinntekt: '0',
            inntektFraUtland: '0',
            andreInntekter: { valg: 'NEI' },
            noeSomKanPaavirkeInntekten: { valg: 'NEI' },
        },
    },
}

const Klargjort = ({ soeknad, children }) => {
    const { dispatch } = useSoknadContext()
    const [klar, settKlar] = useState(false)
    useEffect(() => {
        dispatch({ type: ActionTypes.OPPDATER_KLADD, payload: soeknad })
        settKlar(true)
    }, [dispatch, soeknad])
    return klar ? children : null
}

const Status = () => {
    const { state } = useSoknadContext()
    return <output data-testid="status">{JSON.stringify({ path: useLocation().pathname, state })}</output>
}

const setup = (soeknad = kladd) =>
    render(
        <I18nextProvider i18n={i18n}>
            <MemoryRouter initialEntries={['/skjema/steg/oppsummering']}>
                <SoknadProvider>
                    <Klargjort soeknad={soeknad}>
                        <Routes>
                            <Route path="/skjema/steg" element={<SoknadDialog />}>
                                <Route path="oppsummering" element={<OppsummeringSteg />} />
                                <Route path="dokumentasjon" element={<p>Dokumentasjon</p>} />
                            </Route>
                            <Route path="/skjema/sendt" element={<SoknadKvittering />} />
                        </Routes>
                        <Status />
                    </Klargjort>
                </SoknadProvider>
            </MemoryRouter>
        </I18nextProvider>
    )

const status = () => JSON.parse(screen.getByTestId('status').textContent)
const kvittering = () => screen.findByRole('heading', { name: i18n.t('soeknadKvittering.tittel') })

beforeEach(async () => {
    vi.clearAllMocks()
    vi.useFakeTimers({ toFake: ['Date'] })
    vi.setSystemTime(new Date(2026, 8, 30, 12))
    await i18n.changeLanguage('nb')
    sendSoeknad.mockResolvedValue(200)
    lagreKladd.mockImplementation(async (soeknad) => soeknad)
})
afterEach(() => {
    cleanup()
    vi.useRealTimers()
})

describe('Innsending fra oppsummering', () => {
    it.each([
        ['nb', nb],
        ['nn', nn],
        ['en', en],
    ])('sender én søknad med kontraktformat og tekster på %s før kvittering', async (spraak, tekster) => {
        await i18n.changeLanguage(spraak)
        setup({ ...kladd, spraak })
        fireEvent.click(screen.getByRole('button', { name: tekster['knapp.sendSoeknad'] }))

        await kvittering()
        expect(sendSoeknad).toHaveBeenCalledTimes(1)
        const request = sendSoeknad.mock.calls[0][0]
        expect(Object.keys(request)).toEqual(['soeknader'])
        expect(request.soeknader).toHaveLength(1)
        expect(request.soeknader[0]).toMatchObject({
            type: 'UTVIDET_OMSTILLINGSSTOENAD',
            spraak,
            soeker: { fornavn: { svar: 'KALD' }, foedselsnummer: { svar: '24876696580' } },
            inntekt: {
                arbeidsinntekt: {
                    spoersmaal: tekster['kontrakt.arbeidsinntekt'],
                    svar: { innhold: '250000' },
                },
            },
        })

        expect(request.soeknader[0]).not.toHaveProperty('skjema')
        await waitFor(() => expect(status().state).toEqual(tomSoeknad))
        expect(mocks.logEvent).toHaveBeenCalledWith('send soknad', { type: 'UTVIDET_OMSTILLINGSSTOENAD' })
        expect(lagreKladd).not.toHaveBeenCalled()
    })

    describe('Oppsummering av inntekt neste år', () => {
        const medNesteAar = {
            ...kladd,
            skjema: {
                ...kladd.skjema,
                inntekt: {
                    ...kladd.skjema.inntekt,
                    arbeidsinntektNesteAar: '345000',
                    naeringsinntektNesteAar: '0',
                    inntektFraUtlandNesteAar: '12000',
                    andreInntekterNesteAar: { valg: 'JA', inntekt: '4000', beskrivelse: 'Utleie neste år' },
                    noeSomKanPaavirkeInntektenNesteAar: {
                        valg: 'JA',
                        grunnTilPaavirkelseAvInntekt: 'ANNEN_GRUNN',
                        beskrivelse: 'Ny jobb neste år',
                    },
                },
            },
        }

        beforeEach(() => {
            vi.useFakeTimers({ toFake: ['Date'] })
            vi.setSystemTime(new Date(2026, 9, 1))
        })

        it.each(['nb', 'nn', 'en'])('sender begge års inntekt fra oppsummeringen på %s', async (spraak) => {
            await i18n.changeLanguage(spraak)
            setup({ ...medNesteAar, spraak })
            fireEvent.click(screen.getByRole('button', { name: i18n.t('knapp.sendSoeknad') }))
            await kvittering()
            const kontrakt = sendSoeknad.mock.calls[0][0].soeknader[0]
            expect(kontrakt.inntekt.arbeidsinntekt.svar.innhold).toBe('250000')
            expect(kontrakt.inntektNesteAar).toMatchObject({
                arbeidsinntekt: { svar: { innhold: '345000' } },
                andreInntekter: {
                    valg: { spoersmaal: i18n.t('inntekt.nesteAar.andreInntekter') },
                    inntekt: { svar: { innhold: '4000' } },
                },
                noeSomKanPaavirkeInntekten: { beskrivelse: { svar: { innhold: 'Ny jobb neste år' } } },
            })
        })

        it.each(['nb', 'nn', 'en'])('viser begge år med riktige spørsmål og formaterte beløp på %s', async (spraak) => {
            await i18n.changeLanguage(spraak)
            setup(medNesteAar)
            expect(screen.getByRole('heading', { name: i18n.t('skjema.inntekt'), level: 3 })).toBeDefined()
            const innevaerende = screen.getByText(i18n.t('inntekt.innevaerendeAar.tittel'), { selector: 'dt' })
            const nesteAar = screen.getByText(i18n.t('inntekt.nesteAar.tittel'), { selector: 'dt' })
            const innevaerendeSvar = innevaerende.nextElementSibling.querySelector('dl')
            const nesteAarSvar = nesteAar.nextElementSibling.querySelector('dl')
            expect(innevaerende.closest('dl')).toBe(nesteAar.closest('dl'))
            expect(within(innevaerendeSvar).getByText(i18n.t('kontrakt.arbeidsinntekt'))).toBeDefined()
            expect(within(nesteAarSvar).getByText(i18n.t('kontrakt.arbeidsinntekt'))).toBeDefined()
            const locale = spraak === 'en' ? 'en-GB' : spraak === 'nn' ? 'nn-NO' : 'nb-NO'
            expect(
                within(innevaerendeSvar).getByText(new Intl.NumberFormat(locale).format(250000), {
                    normalizer: (text) => text,
                })
            ).toBeDefined()
            expect(
                within(nesteAarSvar).getByText(new Intl.NumberFormat(locale).format(345000), {
                    normalizer: (text) => text,
                })
            ).toBeDefined()
            expect(screen.getByText(i18n.t('inntekt.nesteAar.andreInntekter'))).toBeDefined()
            expect(screen.getByText('Utleie neste år')).toBeDefined()
            expect(screen.getByText('Ny jobb neste år')).toBeDefined()
            expect(
                screen
                    .getAllByRole('link', { name: i18n.t('oppsummering.endreSvar') })
                    .filter((link) => link.getAttribute('href') === '/skjema/steg/inntekt')
            ).toHaveLength(1)
        })

        it('skjuler gamle oppfølgingssvar når valget er Nei', () => {
            setup({
                ...medNesteAar,
                skjema: {
                    ...medNesteAar.skjema,
                    inntekt: {
                        ...medNesteAar.skjema.inntekt,
                        andreInntekterNesteAar: {
                            ...medNesteAar.skjema.inntekt.andreInntekterNesteAar,
                            valg: 'NEI',
                        },
                        noeSomKanPaavirkeInntektenNesteAar: {
                            ...medNesteAar.skjema.inntekt.noeSomKanPaavirkeInntektenNesteAar,
                            valg: 'NEI',
                        },
                    },
                },
            })
            expect(screen.queryByText('Utleie neste år')).toBeNull()
            expect(screen.queryByText('Ny jobb neste år')).toBeNull()
        })

        it('viser ikke neste år uten svar eller utenfor perioden', () => {
            const { unmount } = setup()
            expect(screen.queryByText(i18n.t('inntekt.nesteAar.tittel'), { selector: 'dt' })).toBeNull()
            expect(screen.getByText(i18n.t('inntekt.innevaerendeAar.tittel'), { selector: 'dt' })).toBeDefined()
            unmount()
            vi.setSystemTime(new Date(2027, 0, 1))
            setup(medNesteAar)
            expect(screen.queryByText(i18n.t('inntekt.nesteAar.tittel'), { selector: 'dt' })).toBeNull()
            expect(screen.queryByText('Utleie neste år')).toBeNull()
        })
    })

    it('venter på svaret og hindrer dobbel innsending, tilbake og avbryt mens den sender', async () => {
        let fullfoer
        sendSoeknad.mockImplementation(
            () =>
                new Promise((resolve) => {
                    fullfoer = resolve
                })
        )
        setup()
        const knapp = screen.getByRole('button', { name: 'Send søknad' })
        fireEvent.click(knapp)
        fireEvent.click(knapp)
        fireEvent.submit(knapp.closest('form'))
        expect(sendSoeknad).toHaveBeenCalledTimes(1)
        expect(status().path).toBe('/skjema/steg/oppsummering')
        expect(status().state.harSamtykket).toBe(true)
        expect(screen.getByRole('button', { name: nb['knapp.tilbake'] }).disabled).toBe(true)
        expect(screen.getByRole('button', { name: nb['knapp.avbryt'] }).disabled).toBe(true)
        fullfoer(200)
        await kvittering()
    })

    it('beholder søknaden ved feil, fokuserer feilmeldingen og tillater nytt forsøk', async () => {
        sendSoeknad.mockRejectedValueOnce(new Error('nettverksfeil'))
        setup()
        fireEvent.click(screen.getByRole('button', { name: 'Send søknad' }))
        const feil = await screen.findByRole('link', { name: nb['oppsummering.feilVedSending'] })
        expect(feil.getAttribute('href')).toBe('#navigasjon-send')
        await waitFor(() =>
            expect(document.activeElement).toBe(screen.getByRole('heading', { name: nb['skjema.feil'] }))
        )
        expect(status().path).toBe('/skjema/steg/oppsummering')
        expect(status().state).toEqual(kladd)
        expect(mocks.logEvent).not.toHaveBeenCalled()
        fireEvent.click(screen.getByRole('button', { name: 'Send søknad' }))
        await kvittering()
        expect(sendSoeknad).toHaveBeenCalledTimes(2)
    })

    it('viser feil uten API-kall når kladden ikke kan mappes til kontrakten', async () => {
        setup({ ...kladd, skjema: {} })
        fireEvent.click(screen.getByRole('button', { name: 'Send søknad' }))
        await screen.findByText(nb['oppsummering.feilVedSending'])
        expect(sendSoeknad).not.toHaveBeenCalled()
        expect(status().state.skjema).toEqual({})
        expect(status().path).toBe('/skjema/steg/oppsummering')
    })

    it('lagrer kladden når brukeren går tilbake uten å sende', async () => {
        setup()
        fireEvent.click(screen.getByRole('button', { name: nb['knapp.tilbake'] }))
        await waitFor(() => expect(status().path).toBe('/skjema/steg/dokumentasjon'))
        expect(lagreKladd).toHaveBeenCalledWith({ ...kladd, aktivtSteg: 'dokumentasjon' })
        expect(sendSoeknad).not.toHaveBeenCalled()
    })

    it('har ingen automatiske tilgjengelighetsfeil med send-knapp og sendingsfeil', async () => {
        sendSoeknad.mockRejectedValueOnce(new Error('nettverksfeil'))
        const { container } = setup()
        fireEvent.click(screen.getByRole('button', { name: 'Send søknad' }))
        await screen.findByText(nb['oppsummering.feilVedSending'])
        const result = await axe.run(container, {
            rules: { region: { enabled: false }, 'color-contrast': { enabled: false } },
        })
        expect(result.violations).toEqual([])
    })
})
