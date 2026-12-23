import { requestTokenxOboToken, validateIdportenToken } from '@navikt/oasis'

export interface Tokentjenester {
    validateIdportenToken: typeof validateIdportenToken
    requestTokenxOboToken: typeof requestTokenxOboToken
}

export const oasis: Tokentjenester = { validateIdportenToken, requestTokenxOboToken }
