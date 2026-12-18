import { Page } from '@navikt/ds-react'
import type { ReactNode } from 'react'
import { Outlet, Route, Routes, useMatch } from 'react-router'
import { GlobalErrorAlert } from '~components/felles/globalErrorAlert/GlobalErrorAlert'
import { SideLaster } from '~components/felles/SideLaster'
import { SkjemaTittel } from '~components/felles/SkjemaTittel'
import SystemUtilgjengelig from './components/felles/systemUtilgjengelig/SystemUtilgjengelig'
import SideIkkeFunnet from './components/SideIkkeFunnet'
import { FortsettSoeknadModal } from './components/soknad/FortsettSoeknadModal'
import { InntektSteg } from './components/soknad/inntekt/Inntekt'
import { OppsummeringSteg } from './components/soknad/oppsummering/OppsummeringSteg'
import Personopplysninger from './components/soknad/Personopplysninger'
import { SoeknadStegRute } from './components/soknad/SoeknadSteg'
import SoknadDialog from './components/soknad/SoknadDialog'
import SoknadForside from './components/soknad/SoknadForside'
import SoknadKvittering from './components/soknad/SoknadKvittering'
import { SituasjonenDinSteg } from './components/soknad/situasjonenDin/SituasjonenDin'
import { UtdanningOgTiltakSteg } from './components/soknad/utdanningOgTiltak/UtdanningOgTiltak'
import UgyldigSoeker from './components/UgyldigSoeker'
import { FeatureToggleNavn, FeatureToggleStatus, useFeatureToggle } from './context/featureToggle/FeatureToggleContext'
import { useSoknadContext } from './context/soknad/SoknadContext'
import { useAnalytics } from './hooks/useAnalytics'
import useInnloggetBruker from './hooks/useInnloggetBruker'
import { useLanguage } from './hooks/useLanguage'
import useSoeknad from './hooks/useSoeknad'

const SoeknadSide = ({ children }: { children: ReactNode }) => (
    <Page>
        <Page.Block className="soeknad-page-block" role="main" width="xl">
            {children}
        </Page.Block>
    </Page>
)

const Soeknad = () => {
    const lasterBruker = useInnloggetBruker()
    useAnalytics()
    useLanguage()
    const { state } = useSoknadContext()
    const lasterSoeknad = useSoeknad(lasterBruker)

    if (lasterBruker || lasterSoeknad) return <SideLaster />

    return (
        <>
            <SkjemaTittel />
            <FortsettSoeknadModal />
            <SoeknadSide>
                <Routes>
                    <Route index path={'/'} element={<SoknadForside />} />

                    <Route path={'skjema'} element={<Outlet />}>
                        <Route path={'steg'} element={<SoknadDialog />}>
                            <Route
                                path={'personopplysninger'}
                                element={
                                    <SoeknadStegRute>
                                        <Personopplysninger />
                                    </SoeknadStegRute>
                                }
                            />
                            <Route path={'situasjonen-din'} element={<SituasjonenDinSteg />} />
                            <Route path={'utdanning-og-tiltak'} element={<UtdanningOgTiltakSteg />} />
                            <Route path={'inntekt'} element={<InntektSteg />} />
                            <Route path={'oppsummering'} element={<OppsummeringSteg />} />
                        </Route>
                    </Route>

                    <Route path={'/skjema/sendt'} element={<SoknadKvittering />} />

                    <Route path={'/ugyldig-alder'} element={<UgyldigSoeker />} />

                    <Route path={'*'} element={<SideIkkeFunnet />} />
                </Routes>
                {state.error && <GlobalErrorAlert message={state.error} />}
            </SoeknadSide>
        </>
    )
}

const App = () => {
    const erSoeknadStengtToggle = useFeatureToggle(FeatureToggleNavn.STENG_FORLENGET_OMS_SOEKNAD)
    const viserFeilside = useMatch('/system-utilgjengelig')

    if (viserFeilside || erSoeknadStengtToggle?.status === FeatureToggleStatus.PAA) return <SystemUtilgjengelig />

    if (!erSoeknadStengtToggle) return <SideLaster />

    return <Soeknad />
}

export default App
