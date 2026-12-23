import { config } from 'dotenv'

config()

function påkrevdMiljøvariabel(navn: string): string {
    const verdi = process.env[navn]
    if (!verdi) throw new Error(`Mangler miljøvariabelen ${navn}`)
    return verdi
}

const env = {
    isProdCluster: process.env.NAIS_CLUSTER_NAME === 'prod-gcp',
    isSelvbetjeningUIApp: process.env.NAIS_APP_NAME === 'selvbetjening-ui',
}

// Leses ved bruk, så mock-serveren kan starte uten API_URL, AUDIENCE og NAIS_APP_NAME.
const app = {
    get basePath() {
        return påkrevdMiljøvariabel('BASE_PATH')
    },
    get apiUrl() {
        return påkrevdMiljøvariabel('API_URL')
    },
    port: process.env.PORT || 8080,
    get targetAudience() {
        return påkrevdMiljøvariabel('AUDIENCE')
    },
    get appNavn() {
        return påkrevdMiljøvariabel('NAIS_APP_NAME')
    },
}

const sanity = {
    token: process.env.SANITY_API_TOKEN,
    dataset: 'selvbetjening-ui',
    projectId: process.env.SANITY_PROJECT_ID,
}

const featureToggle = {
    host: process.env.UNLEASH_SERVER_API_URL || '',
    token: process.env.UNLEASH_SERVER_API_TOKEN || '',
    applicationName: process.env.NAIS_APP_NAME || '',
}

export default {
    app,
    env,
    sanity,
    featureToggle,
}
