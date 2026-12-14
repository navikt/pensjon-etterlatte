import { basePath, getById } from '../util/cy-functions'

describe('Skal avbryte en soeknad', () => {
    const startSoeknad = () => {
        // Gå til søknad med eksisterende kladd
        cy.intercept('POST', `${basePath}/api/feature`, { fixture: 'featureToggles' }).as('hentFeatureToggles')
        cy.intercept('GET', `${basePath}/api/person/innlogget?soeknadType=OMSTILLINGSSTOENAD`, {
            fixture: 'testbruker',
        }).as('hentInnloggetPerson')
        cy.intercept('GET', `${basePath}/api/api/kladd`, { fixture: 'kladd' }).as('hentSoeknad')
        cy.intercept('GET', `${basePath}/api/api/sak/oms/har_sak`, { harOMSSak: true }).as(
            'hentOmsSakStatus'
        )

        cy.visit('localhost:5173/forlenget-omstillingsstonad/soknad', {
            onBeforeLoad: (obj) => {
                Object.defineProperty(obj.navigator, 'language', { value: 'nb-NO' })
            },
        })
        cy.injectAxe()
        cy.wait(['@hentFeatureToggles'])
        cy.wait(['@hentInnloggetPerson'])
        cy.wait(['@hentSoeknad', '@hentOmsSakStatus'])

        getById('fortsett_soeknad').click()
        cy.url().should('include', 'skjema/steg')
    }

    it('Fortsett søknad etter å ha trykket avbryt', () => {
        startSoeknad()

        getById('avbryt-btn').click()

        getById('avbryt-nei-btn').click()
        cy.url().should('include', 'skjema/steg')
    })

    it('Avbryt og fortsett senere', () => {
        startSoeknad()
        cy.intercept('POST', `${basePath}/api/api/kladd`, {}).as('lagreSoeknad')
        cy.intercept('https://www.nav.no/omstillingsstonad', {
            statusCode: 200,
        })
        getById('avbryt-btn').click()

        getById('avbryt-ja-btn').click()
        cy.wait('@lagreSoeknad').its('request.body.aktivtSteg').should('eq', 'personopplysninger')
        cy.url().should('include', 'https://www.nav.no/omstillingsstonad')
    })

    it('Avbryt og slett søknad', () => {
        Cypress.on('uncaught:exception', () => {
            return false
        })
        cy.intercept('https://www.nav.no/omstillingsstonad', {
            statusCode: 200,
        })
        startSoeknad()

        getById('avbryt-btn').click()

        cy.intercept('DELETE', `${basePath}/api/api/kladd`, {}).as('slettSoeknad')
        getById('slett-soeknad').click()
        cy.wait(['@slettSoeknad']) // Verifiser at slett kladd blir kalt
        cy.url().should('include', 'https://www.nav.no/omstillingsstonad')
    })
})
