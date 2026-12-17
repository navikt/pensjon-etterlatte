import { CheckmarkCircleIcon, InformationSquareIcon } from '@navikt/aksel-icons'
import { BodyLong, Box, Button, Heading, HStack, InfoCard, Link, LinkCard, List, VStack } from '@navikt/ds-react'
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
                <Heading level="2" size="large">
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
                <Heading level="3" size="medium" spacing>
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
                    <VStack gap="space-16">
                        <Heading level="3" size="medium" id="dokumentasjon-utdanning-tittel">
                            {t('soeknadKvittering.dokumentasjon.tittel')}
                        </Heading>
                        <BodyLong>{t('soeknadKvittering.dokumentasjon.ingress')}</BodyLong>
                        <List>
                            <List.Item>{t('forside.foerDuSoeker.innhold.li1')}</List.Item>
                            <List.Item>{t('forside.foerDuSoeker.innhold.li2')}</List.Item>
                            <List.Item>{t('forside.foerDuSoeker.innhold.li3')}</List.Item>
                            <List.Item>{t('forside.foerDuSoeker.innhold.li4')}</List.Item>
                        </List>
                        <BodyLong>{t('forside.foerDuSoeker.innhold.del2')}</BodyLong>
                        <BodyLong>
                            {t('soeknadKvittering.dokumentasjon.ettersending.foer')}{' '}
                            <Link href={t('forside.harSoektOms.innhold.li2.lenke.href')} inlineText>
                                {t('soeknadKvittering.dokumentasjon.ettersending.lenke')}
                            </Link>{' '}
                            {t('soeknadKvittering.dokumentasjon.ettersending.etter')}
                        </BodyLong>
                    </VStack>
                </Box>
            )}
            <Box as="section" aria-labelledby="andre-stoenader-tittel" marginBlock="space-0 space-32">
                <Heading level="3" size="medium" spacing id="andre-stoenader-tittel">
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
            <Box marginBlock="space-0 space-32">
                <InfoCard data-color="info" as="section" aria-labelledby="meld-fra-om-endringer-tittel">
                    <InfoCard.Header icon={<InformationSquareIcon aria-hidden />}>
                        <InfoCard.Title as="h3" id="meld-fra-om-endringer-tittel">
                            {t('soeknadKvittering.endring.tittel')}
                        </InfoCard.Title>
                    </InfoCard.Header>
                    <InfoCard.Content>
                        <BodyLong>
                            {t('soeknadKvittering.endring.informasjon')}{' '}
                            {t('soeknadKvittering.endring.rettigheter.informasjon')}{' '}
                            <Link href={t('soeknadKvittering.endring.rettigheter.lenke.href')} inlineText>
                                {t('soeknadKvittering.endring.rettigheter.lenke.tekst')}
                            </Link>
                        </BodyLong>
                    </InfoCard.Content>
                </InfoCard>
            </Box>
            <HStack marginBlock="space-0 space-72" justify="center">
                <Button as="a" variant="secondary" href={t('soeknadKvittering.seSaken.informasjon.lenkeMittNAV.href')}>
                    {t('soeknadKvittering.gaaTilMittNav')}
                </Button>
            </HStack>
        </>
    )
}

export default SoknadKvittering
