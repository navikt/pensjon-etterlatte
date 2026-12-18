import { createContext, ReactNode, useContext, useEffect, useState } from 'react'
import { hentFeatureToggles } from '~api/api'
import { logger } from '~utils/logger'

export enum FeatureToggleStatus {
    PAA = 'PAA',
    AV = 'AV',
    UDEFINERT = 'UDEFINERT',
    HENTING_FEILET = 'HENTING_FEILET',
}

export enum FeatureToggleNavn {
    OMS_SOEKNAD_NYTT_INNTEKT_STEG = 'oms-soeknad-nytt-inntekt-steg',
    STENG_FORLENGET_OMS_SOEKNAD = 'steng-forlenget-oms-soeknad',
}

export interface FeatureToggle {
    name: FeatureToggleNavn
    status: FeatureToggleStatus
}

const featureTogglesContext = createContext<FeatureToggle[] | undefined>([])

export const ProvideFeatureToggleContext = ({ children }: { children: ReactNode | Array<ReactNode> }) => {
    const [featureToggles, setFeatureToggles] = useState<FeatureToggle[]>()

    useEffect(() => {
        hentFeatureToggles()
            .then(setFeatureToggles)
            .catch((error: unknown) => {
                logger.generalError({ message: 'Kunne ikke hente feature-toggles', error: String(error) })
                setFeatureToggles(
                    Object.values(FeatureToggleNavn).map((name) => ({
                        name,
                        status: FeatureToggleStatus.HENTING_FEILET,
                    }))
                )
            })
    }, [])

    return <featureTogglesContext.Provider value={featureToggles}>{children}</featureTogglesContext.Provider>
}

export const useFeatureToggle = (featureToggleNavn: FeatureToggleNavn): FeatureToggle | undefined => {
    const featureToggles = useContext(featureTogglesContext)
    if (!featureToggles) return undefined

    return (
        featureToggles.find((toggle) => toggle.name === featureToggleNavn) ?? {
            name: featureToggleNavn,
            status: FeatureToggleStatus.UDEFINERT,
        }
    )
}
