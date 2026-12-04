import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { Inntekt } from '../typer/skjema'
import { erGyldigBeloep, formaterBeloep, klargjoerInntekt, normaliserBeloep } from './inntekt'

describe('Beløp', () => {
    it.each(['0', '1', '250 000', '1\u00a0000', '99999999999999999999'])('godtar %s', (verdi) => {
        expect(erGyldigBeloep(verdi)).toBe(true)
    })

    it.each(['', ' ', '-1', '1.5', '1,5', '1e3', '+1', 'abc'])('avviser %s', (verdi) => {
        expect(erGyldigBeloep(verdi)).toBe(false)
    })

    it('fjerner mellomrom uten avrunding eller endring av ugyldige tegn', () => {
        expect(normaliserBeloep('999 999 999 999 999 999')).toBe('999999999999999999')
        expect(normaliserBeloep('-1.5')).toBe('-1.5')
    })

    it('formaterer gyldige beløp med tusenskille', () => {
        expect(formaterBeloep('100000')).toBe('100 000')
        expect(formaterBeloep('1 000')).toBe('1 000')
        expect(formaterBeloep('050')).toBe('50')
        expect(formaterBeloep('000')).toBe('0')
        expect(formaterBeloep('abc')).toBe('abc')
    })
})

describe('Klargjøring av inntektssteget', () => {
    beforeEach(() => {
        vi.useFakeTimers({ toFake: ['Date'] })
        vi.setSystemTime(new Date(2026, 9, 1))
    })
    afterEach(() => vi.useRealTimers())
    const inntekt: Inntekt = {
        arbeidsinntekt: '100 000',
        naeringsinntekt: '0',
        inntektFraUtland: '1 000',
        andreInntekter: { valg: 'JA', inntekt: '2 000', beskrivelse: 'Utleie' },
        noeSomKanPaavirkeInntekten: {
            valg: 'JA',
            grunnTilPaavirkelseAvInntekt: 'ANNEN_GRUNN',
            beskrivelse: 'Endring',
        },
    }

    it('normaliserer alle beløp uten å endre originalen', () => {
        expect(klargjoerInntekt(inntekt)).toEqual({
            ...inntekt,
            arbeidsinntekt: '100000',
            inntektFraUtland: '1000',
            andreInntekter: { ...inntekt.andreInntekter, inntekt: '2000' },
        })
        expect(inntekt.arbeidsinntekt).toBe('100 000')
        expect(inntekt.andreInntekter.inntekt).toBe('2 000')
    })

    it.each(['NEI', 'VET_IKKE'] as const)('fjerner skjulte oppfølgingsverdier ved %s', (valg) => {
        const resultat = klargjoerInntekt({
            ...inntekt,
            andreInntekter: { ...inntekt.andreInntekter, valg },
            noeSomKanPaavirkeInntekten: { ...inntekt.noeSomKanPaavirkeInntekten, valg },
        })
        expect(resultat.andreInntekter).toEqual({ valg })
        expect(resultat.noeSomKanPaavirkeInntekten).toEqual({ valg })
    })

    it('fjerner beskrivelse når grunnen ikke er annen', () => {
        const resultat = klargjoerInntekt({
            ...inntekt,
            noeSomKanPaavirkeInntekten: {
                ...inntekt.noeSomKanPaavirkeInntekten,
                grunnTilPaavirkelseAvInntekt: 'OEKT_STILLINGSPROSENT',
            },
        })
        expect(resultat.noeSomKanPaavirkeInntekten).toEqual({
            valg: 'JA',
            grunnTilPaavirkelseAvInntekt: 'OEKT_STILLINGSPROSENT',
        })
    })

    it('beholder ubesvarte spørsmål i kladden uten å velge et svar', () => {
        const resultat = klargjoerInntekt({
            ...inntekt,
            arbeidsinntekt: '',
            andreInntekter: {},
            noeSomKanPaavirkeInntekten: {},
        })
        expect(resultat.arbeidsinntekt).toBe('')
        expect(resultat.andreInntekter.valg).toBeUndefined()
        expect(resultat.noeSomKanPaavirkeInntekten.valg).toBeUndefined()
    })

    const nesteAar = {
        arbeidsinntektNesteAar: '300 000',
        naeringsinntektNesteAar: '10 000',
        inntektFraUtlandNesteAar: '20 000',
        andreInntekterNesteAar: { valg: 'JA', inntekt: '2 000', beskrivelse: 'Utleie neste år' },
        noeSomKanPaavirkeInntektenNesteAar: {
            valg: 'JA',
            grunnTilPaavirkelseAvInntekt: 'ANNEN_GRUNN',
            beskrivelse: 'Ny jobb',
        },
    } satisfies Partial<Inntekt>

    it('normaliserer beløp for neste år uten å endre originalen', () => {
        const resultat = klargjoerInntekt({ ...inntekt, ...nesteAar })
        expect(resultat).toMatchObject({
            arbeidsinntektNesteAar: '300000',
            naeringsinntektNesteAar: '10000',
            inntektFraUtlandNesteAar: '20000',
            andreInntekterNesteAar: { ...nesteAar.andreInntekterNesteAar, inntekt: '2000' },
            noeSomKanPaavirkeInntektenNesteAar: nesteAar.noeSomKanPaavirkeInntektenNesteAar,
        })
        expect(nesteAar.arbeidsinntektNesteAar).toBe('300 000')
    })

    it.each(['NEI', 'VET_IKKE'] as const)('fjerner skjulte svar neste år ved %s', (valg) => {
        const resultat = klargjoerInntekt({
            ...inntekt,
            ...nesteAar,
            andreInntekterNesteAar: { ...nesteAar.andreInntekterNesteAar, valg },
            noeSomKanPaavirkeInntektenNesteAar: { ...nesteAar.noeSomKanPaavirkeInntektenNesteAar, valg },
        })
        expect(resultat.andreInntekterNesteAar).toEqual({ valg })
        expect(resultat.noeSomKanPaavirkeInntektenNesteAar).toEqual({ valg })
    })

    it('fjerner beskrivelse neste år når grunnen ikke er annen', () => {
        const resultat = klargjoerInntekt({
            ...inntekt,
            ...nesteAar,
            noeSomKanPaavirkeInntektenNesteAar: {
                ...nesteAar.noeSomKanPaavirkeInntektenNesteAar,
                grunnTilPaavirkelseAvInntekt: 'BYTTE_AV_JOBB',
            },
        })
        expect(resultat.noeSomKanPaavirkeInntektenNesteAar).toEqual({
            valg: 'JA',
            grunnTilPaavirkelseAvInntekt: 'BYTTE_AV_JOBB',
        })
    })

    it('beholder ubesvarte neste-årsspørsmål i kladden', () => {
        const resultat = klargjoerInntekt({
            ...inntekt,
            arbeidsinntektNesteAar: '',
            andreInntekterNesteAar: {},
            noeSomKanPaavirkeInntektenNesteAar: {},
        })
        expect(resultat.arbeidsinntektNesteAar).toBe('')
        expect(resultat.andreInntekterNesteAar).toEqual({ valg: undefined })
        expect(resultat.noeSomKanPaavirkeInntektenNesteAar).toEqual({ valg: undefined })
    })

    it.each([new Date(2026, 8, 30), new Date(2027, 0, 1)])(
        'fjerner alle neste-årssvar utenfor perioden på %s',
        (dato) => {
            vi.setSystemTime(dato)
            expect(klargjoerInntekt({ ...inntekt, ...nesteAar })).toEqual(klargjoerInntekt(inntekt))
        }
    )
})
