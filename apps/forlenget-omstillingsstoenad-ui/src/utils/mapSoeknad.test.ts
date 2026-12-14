import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ISoeknad, tomSoeknad } from '../context/soknad/soknad'
import { Language } from '../i18n'
import en from '../locales/en'
import nb from '../locales/nb'
import nn from '../locales/nn'
import { Inntekt, SituasjonenDinKladd, Skjema, UtdanningOgTiltakKladd } from '../typer/skjema'
import utdanning from './fixtures/forlenget_omstillingsstoenad.json'
import samboer from './fixtures/forlenget_omstillingsstoenad_ny_samboer.json'
import tiltak from './fixtures/forlenget_omstillingsstoenad_tiltak.json'
import { mapSoeknad } from './mapSoeknad'

const person = { fornavn: 'KALD', etternavn: 'FOLK', foedselsnummer: '24876696580' }
const tekst = (key: string) => {
    const verdi = Object.entries(nb).find(([noekkel]) => noekkel === key)?.[1]
    if (!verdi) throw new Error(`Mangler oversettelse: ${key}`)
    return verdi
}
const grunnlag: Skjema = {
    situasjonenDinIDag: { nySivilstand: 'INGEN_AV_DELENE' },
    utdanningOgTiltak: { aktivitet: 'INGEN' },
    inntekt: {
        arbeidsinntekt: '250 000',
        naeringsinntekt: '0',
        inntektFraUtland: '0',
        andreInntekter: { valg: 'NEI' },
        noeSomKanPaavirkeInntekten: { valg: 'NEI' },
    },
}
const kladd = (skjema: Skjema = grunnlag): ISoeknad => ({
    ...tomSoeknad,
    harSamtykket: true,
    spraak: Language.NORSK_BOKMAAL,
    skjema,
})

const nesteAar: Inntekt = {
    ...grunnlag.inntekt!,
    arbeidsinntektNesteAar: '345 000',
    naeringsinntektNesteAar: '10 000',
    inntektFraUtlandNesteAar: '2 000',
    andreInntekterNesteAar: { valg: 'JA', inntekt: '30 000', beskrivelse: 'Utleie' },
    noeSomKanPaavirkeInntektenNesteAar: {
        valg: 'JA',
        grunnTilPaavirkelseAvInntekt: 'ANNEN_GRUNN',
        beskrivelse: 'Ny jobb',
    },
}

beforeEach(() => {
    vi.useFakeTimers({ toFake: ['Date'] })
    vi.setSystemTime(new Date(2026, 8, 30, 12))
})
afterEach(() => vi.useRealTimers())

describe('Mapping til kontrakten i felles', () => {
    it.each([new Date(2026, 8, 30, 23, 59), new Date(2027, 0, 1), new Date(2027, 8, 30)])(
        'utelater neste års inntekt utenfor perioden (%s), uten å endre kladden',
        (dato) => {
            vi.setSystemTime(dato)
            const state = kladd({ ...grunnlag, inntekt: nesteAar })
            expect(mapSoeknad(state, person, 'abc123', tekst)).toEqual(mapSoeknad(kladd(), person, 'abc123', tekst))
            expect(mapSoeknad(state, person, 'abc123', tekst)).not.toHaveProperty('inntektNesteAar')
            expect(state.skjema.inntekt?.arbeidsinntektNesteAar).toBe('345 000')
        }
    )

    describe('Neste års inntekt i kontrakten', () => {
        beforeEach(() => vi.setSystemTime(new Date(2026, 9, 1)))

        it.each([new Date(2026, 9, 1), new Date(2026, 11, 31, 23, 59), new Date(2027, 9, 1)])(
            'mapper begge år separat og normaliserer alle beløp (%s)',
            (dato) => {
                vi.setSystemTime(dato)
                const resultat = mapSoeknad(kladd({ ...grunnlag, inntekt: nesteAar }), person, 'abc123', tekst)
                expect(resultat.inntekt.arbeidsinntekt.svar.innhold).toBe('250000')
                expect(resultat.inntektNesteAar).toEqual({
                    arbeidsinntekt: { spoersmaal: tekst('kontrakt.arbeidsinntekt'), svar: { innhold: '345000' } },
                    naeringsinntekt: {
                        inntekt: { spoersmaal: tekst('kontrakt.naeringsinntekt'), svar: { innhold: '10000' } },
                    },
                    afpInntekt: null,
                    inntektFraUtland: { spoersmaal: tekst('kontrakt.inntektFraUtland'), svar: { innhold: '2000' } },
                    andreInntekter: {
                        valg: {
                            spoersmaal: tekst('kontrakt.andreInntekterNesteAar'),
                            svar: { verdi: 'JA', innhold: 'Ja' },
                        },
                        inntekt: { spoersmaal: tekst('kontrakt.sumAndreInntekter'), svar: { innhold: '30000' } },
                        beskrivelse: {
                            spoersmaal: tekst('kontrakt.andreInntekterBeskrivelse'),
                            svar: { innhold: 'Utleie' },
                        },
                    },
                    noeSomKanPaavirkeInntekten: {
                        valg: { spoersmaal: tekst('kontrakt.paavirkeInntekt'), svar: { verdi: 'JA', innhold: 'Ja' } },
                        grunnTilPaavirkelseAvInntekt: {
                            spoersmaal: tekst('kontrakt.grunnTilPaavirkelseAvInntekt'),
                            svar: { verdi: 'ANNEN_GRUNN', innhold: tekst('kontrakt.ANNEN_GRUNN') },
                        },
                        beskrivelse: { spoersmaal: tekst('kontrakt.endringBeskrivelse'), svar: { innhold: 'Ny jobb' } },
                    },
                })
            }
        )

        it.each(['NEI', 'VET_IKKE'] as const)('utelater skjulte oppfølgingssvar ved %s', (valg) => {
            const resultat = mapSoeknad(
                kladd({
                    ...grunnlag,
                    inntekt: {
                        ...nesteAar,
                        andreInntekterNesteAar: { ...nesteAar.andreInntekterNesteAar, valg },
                        noeSomKanPaavirkeInntektenNesteAar: { ...nesteAar.noeSomKanPaavirkeInntektenNesteAar, valg },
                    },
                }),
                person,
                'abc123',
                tekst
            )
            expect(resultat.inntektNesteAar?.andreInntekter).toEqual({ valg: expect.any(Object) })
            expect(resultat.inntektNesteAar?.noeSomKanPaavirkeInntekten).toEqual({ valg: expect.any(Object) })
        })

        it('utelater beskrivelse når inntektsendringen ikke har annen grunn', () => {
            const resultat = mapSoeknad(
                kladd({
                    ...grunnlag,
                    inntekt: {
                        ...nesteAar,
                        noeSomKanPaavirkeInntektenNesteAar: {
                            valg: 'JA',
                            grunnTilPaavirkelseAvInntekt: 'BYTTE_AV_JOBB',
                            beskrivelse: 'Gammelt svar',
                        },
                    },
                }),
                person,
                'abc123',
                tekst
            )
            expect(resultat.inntektNesteAar?.noeSomKanPaavirkeInntekten).not.toHaveProperty('beskrivelse')
        })

        it.each([
            'arbeidsinntektNesteAar',
            'naeringsinntektNesteAar',
            'inntektFraUtlandNesteAar',
            'andreInntekterNesteAar',
            'noeSomKanPaavirkeInntektenNesteAar',
        ] as const)('avviser manglende %s i perioden', (felt) => {
            expect(() =>
                mapSoeknad(
                    kladd({
                        ...grunnlag,
                        inntekt: { ...nesteAar, [felt]: undefined },
                    }),
                    person,
                    'abc123',
                    tekst
                )
            ).toThrow(felt)
        })

        it.each(['arbeidsinntektNesteAar', 'naeringsinntektNesteAar', 'inntektFraUtlandNesteAar'] as const)(
            'avviser ugyldige beløp i %s',
            (felt) => {
                for (const verdi of [' ', '-1', '1.5', '1,5', '1e3', 'abc']) {
                    expect(() =>
                        mapSoeknad(
                            kladd({
                                ...grunnlag,
                                inntekt: { ...nesteAar, [felt]: verdi },
                            }),
                            person,
                            'abc123',
                            tekst
                        )
                    ).toThrow('Beløp må være et heltall')
                }
            }
        )

        it.each<Partial<Inntekt>>([
            { andreInntekterNesteAar: {} },
            { andreInntekterNesteAar: { valg: 'JA' } },
            { andreInntekterNesteAar: { valg: 'JA', inntekt: '0' } },
            { noeSomKanPaavirkeInntektenNesteAar: {} },
            { noeSomKanPaavirkeInntektenNesteAar: { valg: 'JA' } },
            { noeSomKanPaavirkeInntektenNesteAar: { valg: 'JA', grunnTilPaavirkelseAvInntekt: 'ANNEN_GRUNN' } },
        ])('avviser ubesvarte valg og påkrevde oppfølgingsfelt %j', (felt) => {
            expect(() =>
                mapSoeknad(
                    kladd({
                        ...grunnlag,
                        inntekt: { ...nesteAar, ...felt },
                    }),
                    person,
                    'abc123',
                    tekst
                )
            ).toThrow('Mangler påkrevd felt')
        })

        it.each([
            [Language.NORSK_BOKMAAL, nb],
            [Language.NORSK_NYNORSK, nn],
            [Language.ENGELSK, en],
        ] as const)('bruker neste års spørsmål på %s', (spraak, locale) => {
            const resultat = mapSoeknad(
                { ...kladd({ ...grunnlag, inntekt: nesteAar }), spraak },
                person,
                'abc123',
                (key) => locale[key as keyof typeof locale]
            )
            expect(resultat.inntektNesteAar?.andreInntekter.valg).toEqual({
                spoersmaal: locale['inntekt.nesteAar.andreInntekter'],
                svar: { verdi: 'JA', innhold: locale['kontrakt.JA'] },
            })
        })
    })
    it('Mapper utdanning til eksempel-JSON uten kladdmetadata', () => {
        const state = kladd({
            ...grunnlag,
            utdanningOgTiltak: {
                aktivitet: 'UTDANNING',
                utdanning: {
                    studiested: 'OsloMet',
                    studie: 'Sykepleie',
                    startDato: '2026-08-15',
                    sluttDato: '2029-06-15',
                    studieform: 'DELTID',
                    studieprosent: '60',
                },
                aktivitetsplan: 'JA',
            },
        })
        const { mottattDato: _dato, ...forventet } = utdanning
        const { aktivitetsplan: _plan, ...forventetAktivitet } = forventet.utdanningOgTiltak
        expect(mapSoeknad(state, person, 'abc123', tekst)).toEqual({
            ...forventet,
            utdanningOgTiltak: forventetAktivitet,
            inntekt: { ...forventet.inntekt, afpInntekt: null },
            utbetalingsInformasjon: null,
        })
        expect(state.skjema.inntekt?.arbeidsinntekt).toBe('250 000')
    })

    it('Mapper ny samboer til eksempel-JSON med null inntekt (Å2)', () => {
        const state = kladd({
            ...grunnlag,
            situasjonenDinIDag: {
                nySivilstand: 'NY_SAMBOER',
                samboer: {
                    fornavn: 'TRADISJONSBUNDEN',
                    etternavn: 'KØYESENG',
                    foedselsnummer: '13848599411',
                    fellesBarnEllertidligereGift: 'NEI',
                },
            },
            inntekt: { ...grunnlag.inntekt!, arbeidsinntekt: '400000' },
        })
        const { mottattDato: _dato, ...forventet } = samboer
        expect(mapSoeknad(state, person, 'abc123', tekst)).toEqual({
            ...forventet,
            situasjonenDinIDag: {
                nySivilstand: {
                    ...forventet.situasjonenDinIDag.nySivilstand,
                    opplysning: { ...forventet.situasjonenDinIDag.nySivilstand.opplysning, inntekt: null },
                },
            },
            utdanningOgTiltak: {
                aktivitet: {
                    ...forventet.utdanningOgTiltak.aktivitet,
                    svar: { verdi: 'INGEN', innhold: tekst('kontrakt.INGEN') },
                },
            },
            inntekt: { ...forventet.inntekt, afpInntekt: null },
            utbetalingsInformasjon: null,
        })
    })

    it('Mapper ny samboer med fødselsdato når fødselsnummer er ukjent', () => {
        const state = kladd({
            ...grunnlag,
            situasjonenDinIDag: {
                nySivilstand: 'NY_SAMBOER',
                samboer: {
                    fornavn: 'TRADISJONSBUNDEN',
                    etternavn: 'KØYESENG',
                    foedselsdato: '1985-04-14',
                    ukjentFoedselsnummer: true,
                    fellesBarnEllertidligereGift: 'NEI',
                },
            },
        })

        const resultat = mapSoeknad(state, person, 'abc123', tekst)
        expect(resultat.situasjonenDinIDag.nySivilstand.opplysning).toMatchObject({
            type: 'SAMBOER',
            fornavn: { svar: 'TRADISJONSBUNDEN' },
            etternavn: { svar: 'KØYESENG' },
            foedselsdato: { svar: '1985-04-14' },
            fellesBarnEllertidligereGift: { svar: { verdi: 'NEI', innhold: tekst('kontrakt.NEI') } },
            inntekt: null,
        })
        expect(resultat.situasjonenDinIDag.nySivilstand.opplysning).not.toHaveProperty('foedselsnummer')
    })

    it('Mapper tiltak, andre inntekter og inntektsendring til eksempel-JSON', () => {
        const state = kladd({
            ...grunnlag,
            utdanningOgTiltak: {
                aktivitet: 'ARBEIDSRETTET_TILTAK',
                arbeidsrettetTiltak: { tiltak: 'Arbeidstrening', omfang: 'HELTID' },
                aktivitetsplan: 'NEI',
            },
            inntekt: {
                ...grunnlag.inntekt!,
                arbeidsinntekt: '120000',
                andreInntekter: { valg: 'JA', inntekt: '30 000', beskrivelse: 'Utleie av hybel' },
                noeSomKanPaavirkeInntekten: {
                    valg: 'JA',
                    grunnTilPaavirkelseAvInntekt: 'ANNEN_GRUNN',
                    beskrivelse: 'Tiltaket er ferdig til sommeren',
                },
            },
        })
        const { mottattDato: _dato, ...forventet } = tiltak
        expect(mapSoeknad(state, person, 'abc123', tekst)).toEqual({
            ...forventet,
            situasjonenDinIDag: {
                nySivilstand: { ...forventet.situasjonenDinIDag.nySivilstand, opplysning: null },
            },
            utdanningOgTiltak: {
                ...forventet.utdanningOgTiltak,
                aktivitet: {
                    ...forventet.utdanningOgTiltak.aktivitet,
                    svar: { verdi: 'ARBEIDSRETTET_TILTAK', innhold: tekst('kontrakt.ARBEIDSRETTET_TILTAK') },
                },
            },
            inntekt: {
                ...forventet.inntekt,
                afpInntekt: null,
                noeSomKanPaavirkeInntekten: {
                    ...forventet.inntekt.noeSomKanPaavirkeInntekten,
                    grunnTilPaavirkelseAvInntekt: {
                        ...forventet.inntekt.noeSomKanPaavirkeInntekten.grunnTilPaavirkelseAvInntekt,
                        spoersmaal: tekst('kontrakt.grunnTilPaavirkelseAvInntekt'),
                    },
                },
            },
            utbetalingsInformasjon: null,
        })
    })

    it('Sender ikke skjulte svar fra tidligere valg', () => {
        const resultat = mapSoeknad(
            kladd({
                ...grunnlag,
                situasjonenDinIDag: {
                    nySivilstand: 'GIFTET_PAA_NYTT',
                    samboer: { ...person, fellesBarnEllertidligereGift: 'JA' },
                },
                utdanningOgTiltak: {
                    aktivitet: 'INGEN',
                    arbeidsrettetTiltak: { tiltak: 'Gammelt tiltak', omfang: 'DELTID' },
                    aktivitetsplan: 'JA',
                },
                inntekt: {
                    ...grunnlag.inntekt!,
                    andreInntekter: { valg: 'NEI', inntekt: '100', beskrivelse: 'Gammelt svar' },
                    noeSomKanPaavirkeInntekten: { valg: 'VET_IKKE', beskrivelse: 'Gammelt svar' },
                },
            }),
            person,
            'abc123',
            tekst
        )
        expect(resultat.situasjonenDinIDag.nySivilstand.opplysning).toBeNull()
        expect(resultat.utdanningOgTiltak).toEqual({ aktivitet: expect.any(Object) })
        expect(resultat.inntekt.andreInntekter).toEqual({ valg: expect.any(Object) })
        expect(resultat.inntekt.noeSomKanPaavirkeInntekten).toEqual({ valg: expect.any(Object) })
    })

    it.each(['', ' ', '-1', '1.5', '1,5', '1e3', 'abc'])('Avviser ugyldig beløp %s', (verdi) => {
        expect(() =>
            mapSoeknad(
                kladd({
                    ...grunnlag,
                    inntekt: { ...grunnlag.inntekt!, arbeidsinntekt: verdi },
                }),
                person,
                'abc123',
                tekst
            )
        ).toThrow('Beløp må være et heltall')
    })

    it('Avviser ubesvarte påkrevde inntektsspørsmål', () => {
        expect(() =>
            mapSoeknad(
                kladd({
                    ...grunnlag,
                    inntekt: { ...grunnlag.inntekt!, andreInntekter: {} },
                }),
                person,
                'abc123',
                tekst
            )
        ).toThrow('andreInntekter.valg')
        expect(() =>
            mapSoeknad(
                kladd({
                    ...grunnlag,
                    inntekt: { ...grunnlag.inntekt!, noeSomKanPaavirkeInntekten: {} },
                }),
                person,
                'abc123',
                tekst
            )
        ).toThrow('noeSomKanPaavirkeInntekten.valg')
    })

    it('Avviser manglende samtykke og ufullstendig søknad', () => {
        expect(() => mapSoeknad(tomSoeknad, person, 'abc123', tekst)).toThrow('samtykke')
        expect(() => mapSoeknad(kladd({}), person, 'abc123', tekst)).toThrow('situasjonenDinIDag')
        expect(() =>
            mapSoeknad(
                kladd({
                    ...grunnlag,
                    utdanningOgTiltak: { aktivitet: 'UTDANNING' },
                }),
                person,
                'abc123',
                tekst
            )
        ).toThrow('utdanning')
    })

    it.each<[SituasjonenDinKladd, string]>([
        [{}, 'nySivilstand'],
        [{ nySivilstand: 'NY_SAMBOER' }, 'samboer'],
        [{ nySivilstand: 'NY_SAMBOER', samboer: { fornavn: 'Test' } }, 'etternavn'],
        [{ nySivilstand: 'NY_SAMBOER', samboer: { ...person } }, 'fellesBarnEllertidligereGift'],
    ])('Avviser ufullstendig situasjonskladd ved kontraktmapping', (situasjon, felt) => {
        expect(() =>
            mapSoeknad(kladd({ ...grunnlag, situasjonenDinIDag: situasjon }), person, 'abc123', tekst)
        ).toThrow(felt)
    })

    it.each<[UtdanningOgTiltakKladd, string]>([
        [{}, 'aktivitet'],
        [{ aktivitet: 'UTDANNING', utdanning: {} }, 'studiested'],
        [{ aktivitet: 'UTDANNING', utdanning: { studiested: 'Skole' } }, 'studie'],
        [{ aktivitet: 'ARBEIDSRETTET_TILTAK' }, 'arbeidsrettetTiltak'],
        [{ aktivitet: 'ARBEIDSRETTET_TILTAK', arbeidsrettetTiltak: {} }, 'tiltak'],
        [{ aktivitet: 'ARBEIDSRETTET_TILTAK', arbeidsrettetTiltak: { tiltak: 'Tiltak' } }, 'omfang'],
        [
            {
                aktivitet: 'ARBEIDSRETTET_TILTAK',
                arbeidsrettetTiltak: { tiltak: 'Tiltak', omfang: 'HELTID' },
            },
            'aktivitetsplan',
        ],
    ])('Avviser ufullstendig utdannings- og tiltakskladd ved kontraktmapping', (aktivitet, felt) => {
        expect(() => mapSoeknad(kladd({ ...grunnlag, utdanningOgTiltak: aktivitet }), person, 'abc123', tekst)).toThrow(
            felt
        )
    })

    it.each([
        [Language.NORSK_BOKMAAL, nb],
        [Language.NORSK_NYNORSK, nn],
        [Language.ENGELSK, en],
    ] as const)('Mapper utdanningssvar og datoer fra steget på %s, uten skjulte felt', (spraak, locale) => {
        const oversett = (key: string) => locale[key as keyof typeof locale]
        const data: UtdanningOgTiltakKladd = {
            aktivitet: 'UTDANNING',
            utdanning: {
                studiested: 'OsloMet',
                studie: 'Sykepleie',
                startDato: '2026-08-15',
                sluttDato: '2029-06-15',
                studieform: 'HELTID',
                studieprosent: '40',
            },
            arbeidsrettetTiltak: { tiltak: 'Gammelt tiltak', omfang: 'DELTID' },
            aktivitetsplan: 'JA',
        }
        const soeknad = { ...kladd({ ...grunnlag, utdanningOgTiltak: data }), spraak }
        const resultat = mapSoeknad(soeknad, person, 'abc123', oversett).utdanningOgTiltak
        expect(resultat.aktivitet).toEqual({
            spoersmaal: locale['kontrakt.aktivitet'],
            svar: { verdi: 'UTDANNING', innhold: locale['kontrakt.UTDANNING'] },
        })
        expect(resultat.utdanning).toMatchObject({
            studiested: { spoersmaal: locale['kontrakt.studiested'], svar: { innhold: 'OsloMet' } },
            startDato: { spoersmaal: locale['kontrakt.startDato'], svar: { innhold: '2026-08-15' } },
            sluttDato: { spoersmaal: locale['kontrakt.sluttDato'], svar: { innhold: '2029-06-15' } },
            studieform: {
                spoersmaal: locale['kontrakt.studieform'],
                svar: { verdi: 'HELTID', innhold: locale['kontrakt.HELTID'] },
            },
        })
        expect(resultat.utdanning).not.toHaveProperty('studieprosent')
        expect(resultat).not.toHaveProperty('arbeidsrettetTiltak')
        expect(resultat).not.toHaveProperty('aktivitetsplan')
        for (const verdi of ['', undefined]) {
            const ugyldig = {
                ...soeknad,
                skjema: {
                    ...soeknad.skjema,
                    utdanningOgTiltak: { ...data, utdanning: { ...data.utdanning, startDato: verdi } },
                },
            }
            expect(() => mapSoeknad(ugyldig, person, 'abc123', oversett)).toThrow('startDato')
        }
    })

    it.each([
        [Language.NORSK_NYNORSK, nn],
        [Language.ENGELSK, en],
    ] as const)('Bruker spørsmål og svar på valgt språk %s', (spraak, locale) => {
        const oversett = (key: string) => {
            const verdi = Object.entries(locale).find(([noekkel]) => noekkel === key)?.[1]
            if (!verdi) throw new Error(`Mangler oversettelse: ${key}`)
            return verdi
        }
        const resultat = mapSoeknad({ ...kladd(), spraak }, person, 'abc123', oversett)
        expect(resultat.spraak).toBe(spraak)
        expect(resultat.situasjonenDinIDag.nySivilstand).toMatchObject({
            spoersmaal: locale['kontrakt.nySivilstand'],
            svar: { innhold: locale['kontrakt.INGEN_AV_DELENE'] },
        })
    })
})
