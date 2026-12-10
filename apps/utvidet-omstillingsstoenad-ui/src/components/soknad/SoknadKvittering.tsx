import { CheckmarkCircleIcon } from '@navikt/aksel-icons'
import { Alert, BodyLong, BodyShort, Box, Button, Heading, HStack, InfoCard, Link } from '@navikt/ds-react'
import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { useSoknadContext } from '../../context/soknad/SoknadContext'
import { ActionTypes } from '../../context/soknad/soknad'

const SoknadKvittering = () => {
    const { t } = useTranslation()
    const { dispatch } = useSoknadContext()

    useEffect(() => {
        dispatch({ type: ActionTypes.TILBAKESTILL })
        const blokkerTilbakeknapp = () => window.history.pushState(null, document.title, window.location.href)

        blokkerTilbakeknapp()
        window.addEventListener('popstate', blokkerTilbakeknapp)
        return () => window.removeEventListener('popstate', blokkerTilbakeknapp)
    }, [dispatch])

    return (
        <>
            <Box marginBlock="space-0 space-32">
                <Heading level="2" size="medium">
                    {t('soeknadKvittering.tittel')}
                </Heading>
            </Box>
            <Box marginBlock="space-0 space-32">
                <InfoCard data-color="success" as="section" aria-labelledby="soeknad-sendt-tittel">
                    <InfoCard.Header icon={<CheckmarkCircleIcon aria-hidden />}>
                        <InfoCard.Title as="h3" id="soeknad-sendt-tittel">
                            {t('soeknadKvittering.bekreftelse.tittel')}
                        </InfoCard.Title>
                    </InfoCard.Header>
                    <InfoCard.Content>
                        <BodyLong>{t('soeknadKvittering.mottatt')}</BodyLong>
                    </InfoCard.Content>
                </InfoCard>
            </Box>
            <Box marginBlock="space-0 space-48">
                <Heading level="3" size="small" spacing>
                    {t('soeknadKvittering.seSaken.tittel')}
                </Heading>

                <BodyLong>
                    {t('soeknadKvittering.seSaken.informasjon.innhold1')}{' '}
                    <Link href={t('soeknadKvittering.seSaken.informasjon.lenkeMittNAV.href')} inlineText>
                        {t('soeknadKvittering.seSaken.informasjon.lenkeMittNAV.tekst')}
                    </Link>{' '}
                    {t('soeknadKvittering.seSaken.informasjon.innhold2')}{' '}
                    <Link href={t('soeknadKvittering.seSaken.informasjon.lenkeSaksbehandlingstid.href')} inlineText>
                        {t('soeknadKvittering.seSaken.informasjon.lenkeSaksbehandlingstid.tekst')}
                    </Link>
                </BodyLong>
            </Box>
            <Box marginBlock="space-0 space-48">
                <Alert variant={'info'}>
                    <Heading size={'small'}>{t('soeknadKvittering.endring.tittel')}</Heading>

                    <BodyLong>{t('soeknadKvittering.endring.informasjon')}</BodyLong>

                    <ul>
                        <li>
                            <BodyShort>{t('soeknadKvittering.endring.endringsListe.sivilstatus')}</BodyShort>
                        </li>
                        <li>
                            <BodyShort>{t('soeknadKvittering.endring.endringsListe.inntekt')}</BodyShort>
                        </li>
                        <li>
                            <BodyShort>{t('soeknadKvittering.endring.endringsListe.bosted')}</BodyShort>
                        </li>
                    </ul>
                    <BodyLong>
                        {t('soeknadKvittering.endring.rettigheter.informasjon')}&nbsp;
                        <Link href={t('soeknadKvittering.endring.rettigheter.lenke.href')}>
                            {t('soeknadKvittering.endring.rettigheter.lenke.tekst')}
                        </Link>
                    </BodyLong>
                </Alert>
            </Box>
            <Box marginBlock="space-0 space-48">
                <Heading size={'small'}>{t('soeknadKvittering.andreStoenader.tittel')}</Heading>

                <BodyLong>{t('soeknadKvittering.andreStoenader.informasjon')}</BodyLong>

                <ul>
                    <li>
                        <BodyShort>{t('soeknadKvittering.andreStoenader.stoenadListe.skolepenger.tekst')}</BodyShort>
                    </li>
                    <li>
                        <BodyShort>{t('soeknadKvittering.andreStoenader.stoenadListe.barnetilsyn.tekst')}</BodyShort>
                    </li>
                    <li>
                        <BodyShort>{t('soeknadKvittering.andreStoenader.stoenadListe.barnetrygd.tekst')}</BodyShort>
                    </li>
                </ul>

                <BodyShort spacing={true}>
                    {t('soeknadKvittering.andreStoenader.andreInformasjon')}{' '}
                    <Link href={t('soeknadKvittering.andreStoenader.stoenadListe.tillegg.href')}>
                        {t('soeknadKvittering.andreStoenader.stoenadListe.tillegg.tekst')}
                    </Link>
                </BodyShort>
            </Box>
            <HStack marginBlock="space-0 space-72" justify="center">
                <Button
                    variant={'secondary'}
                    type={'button'}
                    onClick={() => (window.location.href = 'https://www.nav.no/omstillingsstonad')}
                >
                    {t('soeknadKvittering.spoersmaal.knapp')}
                </Button>
            </HStack>
        </>
    )
}

export default SoknadKvittering
