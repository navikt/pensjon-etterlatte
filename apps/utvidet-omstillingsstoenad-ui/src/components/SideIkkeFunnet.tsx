import { BugIcon } from '@navikt/aksel-icons'
import { BodyShort, Box, Button, Heading, Link } from '@navikt/ds-react'
import { useTranslation } from 'react-i18next'
import { Panel } from './felles/Panel'

const SideIkkeFunnet = () => {
    const { t } = useTranslation()
    return (
        <Panel>
            <Box marginBlock="space-0 space-48">
                <Box marginBlock="space-16">
                    <Heading size={'medium'}>{t('sideIkkeFunnet.tittel')}</Heading>
                </Box>
                <Box marginBlock="space-16">
                    <BodyShort>{t('sideIkkeFunnet.beskrivelse')}</BodyShort>
                </Box>
                <Box marginBlock="space-0 space-48">
                    <Button as={'a'} href={t('sideIkkeFunnet.gaaTilForsiden.href')}>
                        {t('sideIkkeFunnet.gaaTilForsiden')}
                    </Button>
                </Box>
                <Link href={t('sideIkkeFunnet.feilILenke.href')}>
                    <BugIcon fontSize={20} aria-hidden={true} />
                    {t('sideIkkeFunnet.feilILenke')}
                </Link>
            </Box>
            <Box marginBlock="space-16">
                <Heading size={'medium'}>{t('sideIkkeFunnet.tittel.engelsk')}</Heading>
            </Box>
            <Box marginBlock="space-16">
                <BodyShort spacing>{t('sideIkkeFunnet.beskrivelse.engelsk.del1')}</BodyShort>
                <BodyShort>
                    {t('sideIkkeFunnet.beskrivelse.engelsk.gaaTil')}{' '}
                    <Link href={t('sideIkkeFunnet.gaaTilForsiden.href')} inlineText>
                        {t('sideIkkeFunnet.gaaTilForsiden.engelsk')}
                    </Link>
                    {t('sideIkkeFunnet.beskrivelse.engelsk.del2')}
                </BodyShort>
            </Box>
        </Panel>
    )
}

export default SideIkkeFunnet
