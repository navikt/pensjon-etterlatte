import { basePath, getById } from '../util/cy-functions'

const innevaerendeInntekt = {
    arbeidsinntekt: '250000',
    naeringsinntekt: '0',
    inntektFraUtland: '0',
    andreInntekter: { valg: 'NEI' },
    noeSomKanPaavirkeInntekten: { valg: 'NEI' },
}

const nesteAarsInntekt = {
    arbeidsinntektNesteAar: '345000',
    naeringsinntektNesteAar: '12000',
    inntektFraUtlandNesteAar: '6000',
    andreInntekterNesteAar: { valg: 'JA', inntekt: '4000', beskrivelse: 'Utleie neste år' },
    noeSomKanPaavirkeInntektenNesteAar: {
        valg: 'JA',
        grunnTilPaavirkelseAvInntekt: 'ANNEN_GRUNN',
        beskrivelse: 'Ny jobb neste år',
    },
}

const nesteAarSeksjon = () => cy.get('section[aria-labelledby="inntekt-neste-aar"]')
const neste = () => getById('navigasjon-neste').click()
const forrige = () => cy.contains('button', 'Forrige steg').click()
const svarNesteAar = (felt, valg) => getById(`${felt}NesteAar.valg${valg === 'JA' ? '' : `-${valg}`}`).check()
const grunnNesteAar = () => getById('noeSomKanPaavirkeInntektenNesteAar.grunnTilPaavirkelseAvInntekt')
const lagretInntekt = () => cy.wait('@lagreKladd').its('request.body.skjema.inntekt')

const aapneInntekt = ({ dato = new Date(2026, 9, 1, 12), inntekt = innevaerendeInntekt } = {}) => {
    let kladd = {
        harSamtykket: true,
        spraak: 'nb',
        aktivtSteg: 'inntekt',
        skjema: {
            situasjonenDinIDag: { nySivilstand: 'INGEN_AV_DELENE' },
            utdanningOgTiltak: { aktivitet: 'INGEN' },
            inntekt,
        },
    }

    cy.clock(dato.getTime(), ['Date'])
    cy.intercept('POST', `${basePath}/api/feature`, { fixture: 'featureToggles' })
    cy.intercept('GET', `${basePath}/api/person/innlogget?soeknadType=OMSTILLINGSSTOENAD`, {
        fixture: 'testbruker',
    }).as('hentPerson')
    cy.intercept('GET', `${basePath}/api/api/sak/oms/har_sak`, { harOMSSak: true })
    cy.intercept('GET', `${basePath}/api/api/kladd`, (request) => {
        request.reply({ payload: JSON.stringify(kladd) })
    }).as('hentKladd')
    cy.intercept('POST', `${basePath}/api/api/kladd`, (request) => {
        kladd = request.body
        request.reply({ statusCode: 200, body: {} })
    }).as('lagreKladd')

    cy.visit(`${Cypress.config('baseUrl') || 'http://localhost:5173'}${basePath}/skjema/steg/inntekt`, {
        onBeforeLoad: (win) => {
            Object.defineProperty(win.navigator, 'language', { value: 'nb-NO' })
        },
    })
    cy.wait(['@hentPerson', '@hentKladd'])
    getById('fortsett_soeknad').click()
    cy.contains('h2', /^Inntekten din$/).should('be.visible')
}

describe('Inntekt neste år', { testIsolation: true }, () => {
    for (const [beskrivelse, dato, synlig] of [
        ['30. september rett før midnatt', new Date(2026, 8, 30, 23, 59, 59), false],
        ['1. oktober ved midnatt', new Date(2026, 9, 1), true],
        ['31. desember rett før midnatt', new Date(2026, 11, 31, 23, 59, 59), true],
        ['1. januar ved midnatt', new Date(2027, 0, 1), false],
        ['1. oktober året etter', new Date(2027, 9, 1), true],
    ]) {
        it(`${synlig ? 'viser' : 'skjuler'} neste års inntekt ${beskrivelse}`, () => {
            aapneInntekt({ dato })
            nesteAarSeksjon().should(synlig ? 'exist' : 'not.exist')
            if (synlig) {
                nesteAarSeksjon().within(() => {
                    cy.contains('h3', 'Forventet inntekt neste år').should('be.visible')
                    for (const felt of ['arbeidsinntekt', 'naeringsinntekt', 'inntektFraUtland']) {
                        getById(`${felt}NesteAar`).should('have.value', '0')
                    }
                    cy.get('input[type="radio"]:checked').should('not.exist')
                })
            }
        })
    }

    it('krever beløp, radiovalg og oppfølgingssvar før Neste', () => {
        aapneInntekt()
        for (const felt of ['arbeidsinntekt', 'naeringsinntekt', 'inntektFraUtland']) {
            getById(`${felt}NesteAar`).clear()
        }
        neste()
        for (const felt of [
            'arbeidsinntektNesteAar',
            'naeringsinntektNesteAar',
            'inntektFraUtlandNesteAar',
            'andreInntekterNesteAar.valg',
            'noeSomKanPaavirkeInntektenNesteAar.valg',
        ]) {
            cy.get(`a[href="#${felt}"]`).should('be.visible')
        }
        cy.get('a[href="#arbeidsinntektNesteAar"]').click()
        getById('arbeidsinntektNesteAar').should('have.focus').type('-1')
        getById('naeringsinntektNesteAar').type('0')
        getById('inntektFraUtlandNesteAar').type('0')
        svarNesteAar('andreInntekter', 'JA')
        svarNesteAar('noeSomKanPaavirkeInntekten', 'JA')
        neste()
        cy.get('a[href="#arbeidsinntektNesteAar"]').should('have.text', 'Oppgi et heltall som er 0 eller høyere')
        for (const felt of [
            'andreInntekterNesteAar.inntekt',
            'andreInntekterNesteAar.beskrivelse',
            'noeSomKanPaavirkeInntektenNesteAar.grunnTilPaavirkelseAvInntekt',
        ]) {
            cy.get(`a[href="#${felt}"]`).should('be.visible')
        }
        grunnNesteAar().select('ANNEN_GRUNN')
        neste()
        cy.get('a[href="#noeSomKanPaavirkeInntektenNesteAar.beskrivelse"]').should('be.visible')
        cy.get('@lagreKladd.all').should('have.length', 0)
        cy.location('pathname').should('eq', `${basePath}/skjema/steg/inntekt`)

        nesteAarSeksjon().within(() => {
            cy.contains('button', 'Arbeidsinntekter og andre utbetalinger du skal melde inn').click()
            cy.contains('button', 'Næringsinntekter du skal melde inn').click()
            cy.contains('button', 'Inntekter fra utland du skal melde inn').click()
        })
        cy.injectAxe()
        cy.checkA11y('[role="main"]')
    })

    it('lagrer årene separat, gjenopptar kladd og viser neste års svar i oppsummeringen', () => {
        aapneInntekt()
        for (const [felt, verdi] of [
            ['arbeidsinntektNesteAar', '345000'],
            ['naeringsinntektNesteAar', '12000'],
            ['inntektFraUtlandNesteAar', '6000'],
        ]) {
            getById(felt).clear().type(verdi)
        }
        getById('arbeidsinntektNesteAar').should('have.value', '345 000')
        getById('arbeidsinntekt').should('have.value', '250000')
        svarNesteAar('andreInntekter', 'JA')
        getById('andreInntekterNesteAar.inntekt').type('4000')
        getById('andreInntekterNesteAar.beskrivelse').type('Utleie neste år')
        svarNesteAar('noeSomKanPaavirkeInntekten', 'JA')
        grunnNesteAar().select('ANNEN_GRUNN')
        getById('noeSomKanPaavirkeInntektenNesteAar.beskrivelse').type('Ny jobb neste år')
        neste()
        lagretInntekt().should('deep.eq', { ...innevaerendeInntekt, ...nesteAarsInntekt })
        cy.location('pathname').should('eq', `${basePath}/skjema/steg/dokumentasjon`)

        cy.reload()
        cy.wait('@hentKladd')
        getById('fortsett_soeknad').click()
        cy.contains('h2', /^Dokumentasjon$/).should('be.visible')
        forrige()
        cy.wait('@lagreKladd')
        getById('arbeidsinntektNesteAar').should('have.value', '345000')
        getById('andreInntekterNesteAar.beskrivelse').should('have.value', 'Utleie neste år')
        getById('noeSomKanPaavirkeInntektenNesteAar.beskrivelse').should('have.value', 'Ny jobb neste år')

        neste()
        cy.wait('@lagreKladd')
        cy.contains('h2', /^Dokumentasjon$/).should('be.visible')
        neste()
        cy.wait('@lagreKladd')
        cy.contains('h2', /^Oppsummering$/).should('be.visible')
        cy.contains('h3', /^Inntekten din$/).should('be.visible')
        cy.contains('dt', 'Forventet inntekt i år').siblings('dd').find('dl').should('exist')
        cy.contains('dt', 'Forventet inntekt neste år').siblings('dd').find('dl').should('exist')
        cy.contains(/^345\s000$/).should('be.visible')
        cy.contains(/^250\s000$/).should('be.visible')
        cy.contains('Utleie neste år').should('be.visible')
        cy.contains('Ny jobb neste år').should('be.visible')
        cy.get(`a[href="${basePath}/skjema/steg/inntekt"]`).should('have.length', 1).click()
        getById('arbeidsinntektNesteAar').should('have.value', '345000')
    })

    for (const valg of ['NEI', 'VET_IKKE']) {
        it(`fjerner skjulte oppfølgingssvar ved ${valg} uten å endre inneværende år`, () => {
            aapneInntekt({ inntekt: { ...innevaerendeInntekt, ...nesteAarsInntekt } })
            grunnNesteAar().select('BYTTE_AV_JOBB')
            getById('noeSomKanPaavirkeInntektenNesteAar.beskrivelse').should('not.exist')
            grunnNesteAar().select('ANNEN_GRUNN')
            getById('noeSomKanPaavirkeInntektenNesteAar.beskrivelse').should('have.value', '')

            svarNesteAar('andreInntekter', valg)
            getById('andreInntekterNesteAar.inntekt').should('not.exist')
            svarNesteAar('andreInntekter', 'JA')
            getById('andreInntekterNesteAar.inntekt').should('have.value', '')
            getById('andreInntekterNesteAar.beskrivelse').should('have.value', '')
            svarNesteAar('andreInntekter', valg)
            svarNesteAar('noeSomKanPaavirkeInntekten', valg)
            grunnNesteAar().should('not.exist')
            svarNesteAar('noeSomKanPaavirkeInntekten', 'JA')
            grunnNesteAar().should('have.value', '')
            svarNesteAar('noeSomKanPaavirkeInntekten', valg)
            neste()
            lagretInntekt().should('deep.eq', {
                ...innevaerendeInntekt,
                ...nesteAarsInntekt,
                andreInntekterNesteAar: { valg },
                noeSomKanPaavirkeInntektenNesteAar: { valg },
            })
        })
    }

    it('lagrer ufullstendige svar neste år med Forrige', () => {
        aapneInntekt()
        getById('arbeidsinntektNesteAar').clear()
        svarNesteAar('andreInntekter', 'JA')
        forrige()
        lagretInntekt().should((inntekt) => {
            expect(inntekt).to.deep.include({
                ...innevaerendeInntekt,
                arbeidsinntektNesteAar: '',
                naeringsinntektNesteAar: '0',
                inntektFraUtlandNesteAar: '0',
                andreInntekterNesteAar: { valg: 'JA' },
            })
            expect(inntekt.noeSomKanPaavirkeInntektenNesteAar?.valg).to.be.undefined
        })
        cy.location('pathname').should('eq', `${basePath}/skjema/steg/utdanning-og-tiltak`)
    })

    it('fjerner gamle neste-årsverdier uten validering utenfor perioden', () => {
        aapneInntekt({
            dato: new Date(2027, 0, 1, 12),
            inntekt: { ...innevaerendeInntekt, ...nesteAarsInntekt, arbeidsinntektNesteAar: '-1' },
        })
        nesteAarSeksjon().should('not.exist')
        neste()
        lagretInntekt().should('deep.eq', innevaerendeInntekt)
        cy.contains('h2', /^Dokumentasjon$/).should('be.visible')
        neste()
        cy.wait('@lagreKladd')
        cy.contains('h2', /^Oppsummering$/).should('be.visible')
        cy.contains('dt', 'Forventet inntekt neste år').should('not.exist')
        cy.contains('Utleie neste år').should('not.exist')
        cy.contains('Ny jobb neste år').should('not.exist')
    })
})
