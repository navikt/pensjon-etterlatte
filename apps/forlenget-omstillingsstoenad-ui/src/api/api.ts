import { isAxiosError } from 'axios'
import { type FeatureToggle, FeatureToggleNavn } from '~context/featureToggle/FeatureToggleContext'
import { ISoeknad } from '~context/soknad/soknad'
import { axiosInstance as api, isDev } from './axios'

const GENERELL_FEIL = 'Det skjedde en feil'

const getErrorMessage = (error: unknown) => (error instanceof Error ? error.message : String(error))

/**
 * Henter personalia for innlogget person
 */
export const hentInnloggetPerson = async () => {
    try {
        const response = await api.get('/api/person/innlogget?soeknadType=OMSTILLINGSSTOENAD')
        return response.data
    } catch {
        throw new Error(GENERELL_FEIL)
    }
}

/**
 * Henter info om bruker har OMS-sak fra API-et basert på innlogget bruker sitt fnr.
 */
export const hentHarOmsSak = async () => {
    try {
        const response = await api.get('/api/api/sak/oms/har_sak')
        return response.data
    } catch {
        throw new Error(GENERELL_FEIL)
    }
}

/**
 * Henter søknad fra APIet basert på innlogget bruker sitt fnr.
 */
export const hentSoeknad = async () => {
    try {
        const response = await api.get('/api/api/kladd')
        const soeknad = response.data?.payload
        return soeknad ? JSON.parse(soeknad) : undefined
    } catch (e) {
        const status = isAxiosError(e) ? e.response?.status : undefined
        if (status === 404) return undefined
        if (status === 409) throw new Error('FERDIGSTILT')
        throw new Error(GENERELL_FEIL)
    }
}

export const slettSoeknad = async () => {
    try {
        const response = await api.delete('/api/api/kladd')
        return response.data
    } catch {
        throw new Error(GENERELL_FEIL)
    }
}

/**
 * Lagrer søknad via APIet på innlogget bruker sitt fnr.
 *
 * Skal gi Søknad ID i retur ved lagring ok
 */
export const lagreSoeknad = async (soeknad: ISoeknad) => {
    try {
        const response = await api.post('/api/api/kladd', { ...soeknad, klarForLagring: undefined })
        return response.data
    } catch {
        throw new Error(GENERELL_FEIL)
    }
}

export const lagreKladd = async (soeknad: ISoeknad): Promise<ISoeknad> => {
    const kladd = { ...soeknad, sistLagretDato: new Date(), error: null, visFortsettSoeknadModal: false }
    await lagreSoeknad(kladd)
    return { ...kladd, klarForLagring: false }
}

/**
 * Sender inn ferdigstilt søknad
 */
export const sendSoeknad = async <T>(request: T) => {
    try {
        const response = await api.post('/api/api/soeknad', request)
        return response.status
    } catch (e) {
        throw new Error(`${GENERELL_FEIL}: ${getErrorMessage(e)}`)
    }
}

export const hentFeatureToggles = async () => {
    try {
        const response = await api.post<FeatureToggle[]>('/api/feature', Object.values(FeatureToggleNavn), {
            timeout: 5000,
        })
        return response.data
    } catch (e) {
        throw new Error(`${GENERELL_FEIL}: ${getErrorMessage(e)}`)
    }
}

export const loggFunc = async (data: object) => {
    if (isDev) {
        console.log(
            `Logging til pod er deaktivert for lokal kjøring, returnerer uten å logge dit. Meldinga var: ${JSON.stringify(data)}`
        )
        return
    }

    try {
        const response = await api.post('/api/logg', data)
        return response.status
    } catch (e) {
        throw new Error(`${GENERELL_FEIL}: ${getErrorMessage(e)}`)
    }
}
