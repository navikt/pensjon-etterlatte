import { ErrorSummary, InfoCard, VStack } from '@navikt/ds-react'
import { ReactNode, useEffect, useId, useRef, useState } from 'react'
import { DefaultValues, FieldErrors, FieldPath, FieldValues, FormProvider, useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { useNavigate, useOutletContext } from 'react-router'
import { lagreKladd } from '~api/api'
import { useSoknadContext } from '~context/soknad/SoknadContext'
import { ActionTypes, ISoeknad } from '~context/soknad/soknad'
import { StegPath, stegUrl } from '~typer/steg'
import { getTransKey } from '~utils/translation'
import Navigasjon from '../felles/Navigasjon'

export interface SoeknadStegContext {
    path: StegPath
    tittel: string
    neste?: StegPath
    forrige?: StegPath | '/'
}

export const finnFeil = (errors: FieldErrors): { id: string; melding: string }[] => {
    const feil: { id: string; melding: string }[] = []
    const les = (verdi: unknown, path: string) => {
        if (!verdi || typeof verdi !== 'object') return
        if ('message' in verdi && typeof verdi.message === 'string' && verdi.message) {
            feil.push({ id: path, melding: verdi.message })
            return
        }
        if ('type' in verdi && typeof verdi.type === 'string') {
            feil.push({ id: path, melding: getTransKey({ type: verdi.type, ref: { name: path } }) })
            return
        }
        for (const [key, value] of Object.entries(verdi)) {
            if (key !== 'ref') les(value, path ? `${path}.${key}` : key)
        }
    }
    les(errors, '')
    return feil
}

interface Props<T extends FieldValues> {
    tittel: string
    defaultValues: DefaultValues<T>
    oppdaterSoeknad: (state: ISoeknad, data: T) => ISoeknad
    valider?: (data: T) => { name: FieldPath<T>; message: string }[]
    neste?: StegPath
    forrige?: StegPath | '/'
    shouldUnregister?: boolean
    send?: (soeknad: ISoeknad) => Promise<void>
    children: ReactNode
}

export const SoeknadSteg = <T extends FieldValues>({
    defaultValues,
    oppdaterSoeknad,
    valider,
    neste,
    forrige,
    shouldUnregister = true,
    send,
    children,
}: Props<T>) => {
    const { state, dispatch } = useSoknadContext()
    const { t } = useTranslation()
    const navigate = useNavigate()
    const methods = useForm<T>({ defaultValues, shouldUnregister, shouldFocusError: false })
    const [lagrer, settLagrer] = useState(false)
    const [lagringsfeil, settLagringsfeil] = useState(false)
    const [sendingsfeil, settSendingsfeil] = useState(false)
    const [feilforsok, settFeilforsok] = useState(0)
    const errorRef = useRef<HTMLDivElement>(null)
    const sendingsfeilRef = useRef<HTMLDivElement>(null)
    const sendingsfeilId = useId()
    const opptatt = useRef(false)
    const feil = finnFeil(methods.formState.errors)

    useEffect(() => {
        if (sendingsfeil && !lagringsfeil) sendingsfeilRef.current?.focus()
        else if (feilforsok > 0 || lagringsfeil) errorRef.current?.focus()
    }, [feilforsok, lagringsfeil, sendingsfeil])

    const sendSoeknad = async () => {
        if (!send || opptatt.current) return
        opptatt.current = true
        settLagrer(true)
        settLagringsfeil(false)
        settSendingsfeil(false)
        try {
            await send(state)
        } catch {
            settSendingsfeil(true)
            settFeilforsok((antall) => antall + 1)
        } finally {
            opptatt.current = false
            settLagrer(false)
        }
    }

    const lagre = async (data: T, maal?: StegPath | '/') => {
        if (opptatt.current) return false
        opptatt.current = true
        settLagrer(true)
        settLagringsfeil(false)
        const soeknad = oppdaterSoeknad(state, structuredClone(data))
        dispatch({ type: ActionTypes.OPPDATER_KLADD, payload: soeknad })
        try {
            const kladd = await lagreKladd({
                ...soeknad,
                aktivtSteg: maal && maal !== '/' ? maal : soeknad.aktivtSteg,
            })
            dispatch({ type: ActionTypes.OPPDATER_KLADD, payload: kladd })
            if (maal) navigate(maal === '/' ? '/' : stegUrl(maal))
            return true
        } catch {
            settLagringsfeil(true)
            settFeilforsok((antall) => antall + 1)
            return false
        } finally {
            opptatt.current = false
            settLagrer(false)
        }
    }

    const nesteSteg = methods.handleSubmit(
        (data) => {
            const valideringsfeil = valider?.(data) ?? []
            if (valideringsfeil.length > 0) {
                for (const { name, message } of valideringsfeil) {
                    methods.setError(name, { type: 'manual', message })
                }
                settFeilforsok((antall) => antall + 1)
                return
            }
            return lagre(data, neste)
        },
        () => settFeilforsok((antall) => antall + 1)
    )

    return (
        <FormProvider {...methods}>
            <form
                onSubmit={(event) => {
                    event.preventDefault()
                    if (send) void sendSoeknad()
                    else if (neste) void nesteSteg()
                }}
                noValidate
            >
                <VStack gap="space-32">
                    {(feil.length > 0 || lagringsfeil) && (
                        <ErrorSummary ref={errorRef} heading={t('skjema.feil')}>
                            {feil.map(({ id, melding }) => (
                                <ErrorSummary.Item key={id} href={`#${id}`}>
                                    {t(melding)}
                                </ErrorSummary.Item>
                            ))}
                            {lagringsfeil && (
                                <ErrorSummary.Item href={neste ? '#navigasjon-neste' : '#avbryt-btn'}>
                                    {t('skjema.lagringFeilet')}
                                </ErrorSummary.Item>
                            )}
                        </ErrorSummary>
                    )}
                    {children}
                    {sendingsfeil && (
                        <InfoCard
                            data-color="danger"
                            ref={sendingsfeilRef}
                            tabIndex={-1}
                        >
                            <InfoCard.Header>
                                <InfoCard.Title id={sendingsfeilId}>
                                    {t('oppsummering.feilVedSending.tittel')}
                                </InfoCard.Title>
                            </InfoCard.Header>
                            <InfoCard.Content id={`${sendingsfeilId}-beskrivelse`}>
                                {t('oppsummering.feilVedSending')}
                            </InfoCard.Content>
                        </InfoCard>
                    )}
                    <Navigasjon
                        neste={neste ? () => void nesteSteg() : undefined}
                        send={send ? () => void sendSoeknad() : undefined}
                        forrige={forrige ? () => void lagre(methods.getValues(), forrige) : undefined}
                        disabled={lagrer}
                        fortsettSenere={() => lagre(methods.getValues())}
                    />
                </VStack>
            </form>
        </FormProvider>
    )
}

export const SoeknadStegRute = ({
    children,
    send,
}: {
    children: ReactNode
    send?: (soeknad: ISoeknad) => Promise<void>
}) => {
    const { path, tittel, neste, forrige } = useOutletContext<SoeknadStegContext>()

    return (
        <SoeknadSteg
            key={path}
            tittel={tittel}
            defaultValues={{}}
            oppdaterSoeknad={(soeknad) => ({ ...soeknad, aktivtSteg: path })}
            neste={neste}
            forrige={forrige}
            send={send}
        >
            {children}
        </SoeknadSteg>
    )
}
