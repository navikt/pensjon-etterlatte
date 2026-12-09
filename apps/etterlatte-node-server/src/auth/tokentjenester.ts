import { requestTokenxOboToken, validateIdportenToken } from '@navikt/oasis'

/** Kan byttes ut i tester. */
export interface Tokentjenester {
    validateIdportenToken: typeof validateIdportenToken
    requestTokenxOboToken: typeof requestTokenxOboToken
}

export const oasis: Tokentjenester = { validateIdportenToken, requestTokenxOboToken }
