import { CheckmarkCircleIcon } from '@navikt/aksel-icons'
import {
    Alert,
    BodyLong,
    BodyShort,
    Box,
    Button,
    Heading,
    HStack,
    InfoCard,
    Link,
    LinkCard,
    List,
    VStack,
} from '@navikt/ds-react'
import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router'
import { useSoknadContext } from '../../context/soknad/SoknadContext'
import { ActionTypes } from '../../context/soknad/soknad'

const SoknadKvittering = () => {
    const { t } = useTranslation()
    const { dispatch } = useSoknadContext()
    const [searchParams] = useSearchParams()
    const harUtdanning = searchParams.get('utdanning') === 'true'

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
            {harUtdanning && (
                <Box as="section" aria-labelledby="dokumentasjon-utdanning-tittel" marginBlock="space-0 space-48">
                    <Heading level="3" size="small" spacing id="dokumentasjon-utdanning-tittel">
                        {t('soeknadKvittering.dokumentasjon.tittel')}
                    </Heading>
                    <BodyLong>{t('soeknadKvittering.dokumentasjon.ingress')}</BodyLong>
                    <List>
                        <List.Item>{t('forside.foerDuSoeker.innhold.li1')}</List.Item>
                        <List.Item>{t('forside.foerDuSoeker.innhold.li2')}</List.Item>
                        <List.Item>{t('forside.foerDuSoeker.innhold.li3')}</List.Item>
                        <List.Item>{t('forside.foerDuSoeker.innhold.li4')}</List.Item>
                    </List>
                    <BodyLong spacing>{t('forside.foerDuSoeker.innhold.del2')}</BodyLong>
                    <BodyLong>
                        {t('soeknadKvittering.dokumentasjon.ettersending.foer')}{' '}
                        <Link href={t('forside.harSoektOms.innhold.li2.lenke.href')} inlineText>
                            {t('soeknadKvittering.dokumentasjon.ettersending.lenke')}
                        </Link>{' '}
                        {t('soeknadKvittering.dokumentasjon.ettersending.etter')}
                    </BodyLong>
                </Box>
            )}
            <Box as="section" aria-labelledby="andre-stoenader-tittel" marginBlock="space-0 space-32">
                <Heading level="3" size="small" spacing id="andre-stoenader-tittel">
                    {t('soeknadKvittering.andreStoenader.tittel')}
                </Heading>
                <BodyLong spacing>{t('soeknadKvittering.andreStoenader.informasjon')}</BodyLong>
                <VStack gap="space-16">
                    <LinkCard>
                        <LinkCard.Title as="h4">
                            <LinkCard.Anchor href={t('soeknadKvittering.andreStoenader.stoenadListe.skolepenger.href')}>
                                {t('soeknadKvittering.andreStoenader.stoenadListe.skolepenger.tekst')}
                            </LinkCard.Anchor>
                        </LinkCard.Title>
                        <LinkCard.Description>
                            {t('soeknadKvittering.andreStoenader.stoenadListe.skolepenger.beskrivelse')}
                        </LinkCard.Description>
                    </LinkCard>
                    <LinkCard>
                        <LinkCard.Title as="h4">
                            <LinkCard.Anchor href={t('soeknadKvittering.andreStoenader.stoenadListe.tillegg.href')}>
                                {t('soeknadKvittering.andreStoenader.stoenadListe.tillegg.tekst')}
                            </LinkCard.Anchor>
                        </LinkCard.Title>
                        <LinkCard.Description>
                            {t('soeknadKvittering.andreStoenader.stoenadListe.tillegg.beskrivelse')}
                        </LinkCard.Description>
                    </LinkCard>
                </VStack>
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
