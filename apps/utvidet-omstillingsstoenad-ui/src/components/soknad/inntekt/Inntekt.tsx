import { BodyLong, Box, Heading, Radio, RadioGroup, Select, Textarea, TextField, VStack } from '@navikt/ds-react'
import { useEffect } from 'react'
import { Controller, useFormContext, useWatch } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { useOutletContext } from 'react-router'
import { useSoknadContext } from '../../../context/soknad/SoknadContext'
import { Inntekt as InntektSkjema, Inntektsendring } from '../../../typer/skjema'
import { erMellomOktoberogDesember } from '../../../utils/dato'
import { erGyldigBeloep, formaterBeloep, klargjoerInntekt } from '../../../utils/inntekt'
import { SoeknadSteg, SoeknadStegContext } from '../SoeknadSteg'
import {
    ArbeidsinntekterDuSkalFylleUtReadMore,
    InntekterFraUtlandDuSkalFylleUt,
    NaeringsinntekterDuSkalFylleUtReadMore,
} from './InntektReadMore'

const grunner: Inntektsendring[] = [
    'OEKT_STILLINGSPROSENT',
    'REDUSERT_STILLINGSPROSENT',
    'PERMISJON_UTEN_LOENN',
    'LOENNSOEKNING',
    'ARBEIDSLEDIG',
    'SESONGARBEID',
    'BYTTE_AV_JOBB',
    'ANNEN_GRUNN',
]

const RHFInntektInput = ({
    name,
    label,
    description,
}: {
    name:
        | 'arbeidsinntekt'
        | 'naeringsinntekt'
        | 'inntektFraUtland'
        | 'andreInntekter.inntekt'
        | 'arbeidsinntektNesteAar'
        | 'naeringsinntektNesteAar'
        | 'inntektFraUtlandNesteAar'
        | 'andreInntekterNesteAar.inntekt'
    label: string
    description?: string
}) => {
    const { t, i18n } = useTranslation()
    const { control } = useFormContext<InntektSkjema>()
    return (
        <Controller
            name={name}
            control={control}
            rules={{
                required: t('inntekt.feil.paakrevdBeloep', { felt: label.toLocaleLowerCase(i18n.language) }),
                validate: (verdi) => (!!verdi && erGyldigBeloep(verdi)) || t('inntekt.feil.beloep'),
            }}
            render={({ field, fieldState }) => (
                <TextField
                    {...field}
                    id={name}
                    value={field.value ?? ''}
                    label={label}
                    description={description}
                    error={fieldState.error?.message}
                    inputMode="numeric"
                    htmlSize={25}
                    onChange={(event) => {
                        const verdi = event.target.value
                        if (verdi === '' || erGyldigBeloep(verdi)) field.onChange(formaterBeloep(verdi))
                        else field.onChange(verdi)
                    }}
                />
            )}
        />
    )
}

const RHFInntektsvalg = ({
    name,
    legend,
    feilmelding,
}: {
    name:
        | 'andreInntekter.valg'
        | 'noeSomKanPaavirkeInntekten.valg'
        | 'andreInntekterNesteAar.valg'
        | 'noeSomKanPaavirkeInntektenNesteAar.valg'
    legend: string
    feilmelding: string
}) => {
    const { t } = useTranslation()
    const { control } = useFormContext<InntektSkjema>()
    return (
        <Controller
            name={name}
            control={control}
            rules={{ required: feilmelding }}
            render={({ field, fieldState }) => (
                <RadioGroup {...field} value={field.value ?? ''} legend={legend} error={fieldState.error?.message}>
                    {(['JA', 'NEI', 'VET_IKKE'] as const).map((valg, index) => (
                        <Radio key={valg} value={valg} id={index === 0 ? name : `${name}-${valg}`}>
                            {t(`kontrakt.${valg}`)}
                        </Radio>
                    ))}
                </RadioGroup>
            )}
        />
    )
}

const RHFBeskrivelse = ({
    name,
    label,
    feilmelding,
}: {
    name:
        | 'andreInntekter.beskrivelse'
        | 'noeSomKanPaavirkeInntekten.beskrivelse'
        | 'andreInntekterNesteAar.beskrivelse'
        | 'noeSomKanPaavirkeInntektenNesteAar.beskrivelse'
    label: string
    feilmelding: string
}) => {
    const { t } = useTranslation()
    const { control } = useFormContext<InntektSkjema>()
    return (
        <Controller
            name={name}
            control={control}
            rules={{
                validate: (verdi) => !!verdi?.trim() || feilmelding,
                maxLength: { value: 1000, message: t('inntekt.feil.maksLengde') },
            }}
            render={({ field, fieldState }) => (
                <Textarea
                    {...field}
                    id={name}
                    value={field.value ?? ''}
                    label={label}
                    error={fieldState.error?.message}
                    maxLength={1000}
                    minRows={3}
                    resize="vertical"
                    autoComplete="off"
                    i18n={{
                        counterLeft: t('inntekt.counterLeft'),
                        counterTooMuch: t('inntekt.counterTooMuch'),
                    }}
                />
            )}
        />
    )
}

const Inntekt = () => {
    const { t } = useTranslation()
    const { control, unregister } = useFormContext<InntektSkjema>()
    const andreInntekter = useWatch({ control, name: 'andreInntekter.valg' })
    const paavirkeInntekt = useWatch({ control, name: 'noeSomKanPaavirkeInntekten.valg' })
    const grunn = useWatch({ control, name: 'noeSomKanPaavirkeInntekten.grunnTilPaavirkelseAvInntekt' })
    const visNesteAar = erMellomOktoberogDesember()
    const andreInntekterNesteAar = useWatch({ control, name: 'andreInntekterNesteAar.valg' })
    const paavirkeInntektNesteAar = useWatch({ control, name: 'noeSomKanPaavirkeInntektenNesteAar.valg' })
    const grunnNesteAar = useWatch({
        control,
        name: 'noeSomKanPaavirkeInntektenNesteAar.grunnTilPaavirkelseAvInntekt',
    })

    // Eksplisitt unregister fjerner også kladdens standardverdier, så gamle svar ikke kommer tilbake.
    useEffect(() => {
        if (andreInntekter !== 'JA') unregister(['andreInntekter.inntekt', 'andreInntekter.beskrivelse'])
    }, [andreInntekter, unregister])

    useEffect(() => {
        if (paavirkeInntekt !== 'JA') {
            unregister([
                'noeSomKanPaavirkeInntekten.grunnTilPaavirkelseAvInntekt',
                'noeSomKanPaavirkeInntekten.beskrivelse',
            ])
        } else if (grunn !== 'ANNEN_GRUNN') {
            unregister('noeSomKanPaavirkeInntekten.beskrivelse')
        }
    }, [paavirkeInntekt, grunn, unregister])

    useEffect(() => {
        if (!visNesteAar) {
            unregister([
                'arbeidsinntektNesteAar',
                'naeringsinntektNesteAar',
                'inntektFraUtlandNesteAar',
                'andreInntekterNesteAar',
                'noeSomKanPaavirkeInntektenNesteAar',
            ])
        }
    }, [visNesteAar, unregister])

    useEffect(() => {
        if (andreInntekterNesteAar !== 'JA') {
            unregister(['andreInntekterNesteAar.inntekt', 'andreInntekterNesteAar.beskrivelse'])
        }
    }, [andreInntekterNesteAar, unregister])

    useEffect(() => {
        if (paavirkeInntektNesteAar !== 'JA') {
            unregister([
                'noeSomKanPaavirkeInntektenNesteAar.grunnTilPaavirkelseAvInntekt',
                'noeSomKanPaavirkeInntektenNesteAar.beskrivelse',
            ])
        } else if (grunnNesteAar !== 'ANNEN_GRUNN') {
            unregister('noeSomKanPaavirkeInntektenNesteAar.beskrivelse')
        }
    }, [paavirkeInntektNesteAar, grunnNesteAar, unregister])

    return (
        <VStack gap="space-32">
            <Box
                as="section"
                aria-labelledby="inntekt-innevaerende-aar"
                background="info-soft"
                borderColor="info"
                borderWidth="0 0 0 3"
                padding={{ xs: 'space-16', sm: 'space-24' }}
            >
                <VStack gap="space-32">
                    <VStack gap="space-24">
                        <Heading level="3" size="small" id="inntekt-innevaerende-aar">
                            {t('inntekt.innevaerendeAar.tittel')}
                        </Heading>
                        <BodyLong>{t('inntekt.ingress')}</BodyLong>
                    </VStack>
                    <VStack gap="space-32">
                        <VStack gap="space-16">
                            <RHFInntektInput name="arbeidsinntekt" label={t('kontrakt.arbeidsinntekt')} />
                            <ArbeidsinntekterDuSkalFylleUtReadMore />
                        </VStack>
                        <VStack gap="space-16">
                            <RHFInntektInput name="naeringsinntekt" label={t('kontrakt.naeringsinntekt')} />
                            <NaeringsinntekterDuSkalFylleUtReadMore />
                        </VStack>
                        <VStack gap="space-16">
                            <RHFInntektInput
                                name="inntektFraUtland"
                                label={t('kontrakt.inntektFraUtland')}
                                description={t('inntekt.utlandBeskrivelse')}
                            />
                            <InntekterFraUtlandDuSkalFylleUt />
                        </VStack>
                    </VStack>
                    <VStack gap="space-20">
                        <RHFInntektsvalg
                            name="andreInntekter.valg"
                            legend={t('kontrakt.andreInntekter')}
                            feilmelding={t('inntekt.feil.andreInntekter')}
                        />
                        {andreInntekter === 'JA' && (
                            <>
                                <RHFInntektInput
                                    name="andreInntekter.inntekt"
                                    label={t('kontrakt.sumAndreInntekter')}
                                />
                                <RHFBeskrivelse
                                    name="andreInntekter.beskrivelse"
                                    label={t('kontrakt.andreInntekterBeskrivelse')}
                                    feilmelding={t('inntekt.feil.andreBeskrivelse')}
                                />
                            </>
                        )}
                    </VStack>
                    <VStack gap="space-20">
                        <RHFInntektsvalg
                            name="noeSomKanPaavirkeInntekten.valg"
                            legend={t('kontrakt.paavirkeInntekt')}
                            feilmelding={t('inntekt.feil.paavirkeInntekt')}
                        />
                        {paavirkeInntekt === 'JA' && (
                            <VStack gap="space-20">
                                <Controller
                                    name="noeSomKanPaavirkeInntekten.grunnTilPaavirkelseAvInntekt"
                                    control={control}
                                    rules={{ required: t('inntekt.feil.grunn') }}
                                    render={({ field, fieldState }) => (
                                        <Select
                                            {...field}
                                            id={field.name}
                                            value={field.value ?? ''}
                                            label={t('kontrakt.grunnTilPaavirkelseAvInntekt')}
                                            error={fieldState.error?.message}
                                        >
                                            <option value="">{t('inntekt.velg')}</option>
                                            {grunner.map((verdi) => (
                                                <option key={verdi} value={verdi}>
                                                    {t(`kontrakt.${verdi}`)}
                                                </option>
                                            ))}
                                        </Select>
                                    )}
                                />
                                {grunn === 'ANNEN_GRUNN' && (
                                    <RHFBeskrivelse
                                        name="noeSomKanPaavirkeInntekten.beskrivelse"
                                        label={t('kontrakt.endringBeskrivelse')}
                                        feilmelding={t('inntekt.feil.endringBeskrivelse')}
                                    />
                                )}
                            </VStack>
                        )}
                    </VStack>
                </VStack>
            </Box>
            {visNesteAar && (
                <Box
                    as="section"
                    aria-labelledby="inntekt-neste-aar"
                    background="info-soft"
                    borderColor="info"
                    borderWidth="0 0 0 3"
                    padding={{ xs: 'space-16', sm: 'space-24' }}
                >
                    <VStack gap="space-32">
                        <VStack gap="space-24">
                            <Heading level="3" size="small" id="inntekt-neste-aar">
                                {t('inntekt.nesteAar.tittel')}
                            </Heading>
                            <BodyLong>{t('inntekt.nesteAar.ingress')}</BodyLong>
                        </VStack>
                        <VStack gap="space-32">
                            <VStack gap="space-16">
                                <RHFInntektInput name="arbeidsinntektNesteAar" label={t('kontrakt.arbeidsinntekt')} />
                                <ArbeidsinntekterDuSkalFylleUtReadMore />
                            </VStack>
                            <VStack gap="space-16">
                                <RHFInntektInput name="naeringsinntektNesteAar" label={t('kontrakt.naeringsinntekt')} />
                                <NaeringsinntekterDuSkalFylleUtReadMore />
                            </VStack>
                            <VStack gap="space-16">
                                <RHFInntektInput
                                    name="inntektFraUtlandNesteAar"
                                    label={t('kontrakt.inntektFraUtland')}
                                    description={t('inntekt.utlandBeskrivelse')}
                                />
                                <InntekterFraUtlandDuSkalFylleUt />
                            </VStack>
                        </VStack>
                        <VStack gap="space-20">
                            <RHFInntektsvalg
                                name="andreInntekterNesteAar.valg"
                                legend={t('inntekt.nesteAar.andreInntekter')}
                                feilmelding={t('inntekt.nesteAar.feil.andreInntekter')}
                            />
                            {andreInntekterNesteAar === 'JA' && (
                                <>
                                    <RHFInntektInput
                                        name="andreInntekterNesteAar.inntekt"
                                        label={t('kontrakt.sumAndreInntekter')}
                                    />
                                    <RHFBeskrivelse
                                        name="andreInntekterNesteAar.beskrivelse"
                                        label={t('kontrakt.andreInntekterBeskrivelse')}
                                        feilmelding={t('inntekt.feil.andreBeskrivelse')}
                                    />
                                </>
                            )}
                        </VStack>
                        <VStack gap="space-20">
                            <RHFInntektsvalg
                                name="noeSomKanPaavirkeInntektenNesteAar.valg"
                                legend={t('kontrakt.paavirkeInntekt')}
                                feilmelding={t('inntekt.feil.paavirkeInntekt')}
                            />
                            {paavirkeInntektNesteAar === 'JA' && (
                                <VStack gap="space-20">
                                    <Controller
                                        name="noeSomKanPaavirkeInntektenNesteAar.grunnTilPaavirkelseAvInntekt"
                                        control={control}
                                        rules={{ required: t('inntekt.feil.grunn') }}
                                        render={({ field, fieldState }) => (
                                            <Select
                                                {...field}
                                                id={field.name}
                                                value={field.value ?? ''}
                                                label={t('kontrakt.grunnTilPaavirkelseAvInntekt')}
                                                error={fieldState.error?.message}
                                            >
                                                <option value="">{t('inntekt.velg')}</option>
                                                {grunner.map((verdi) => (
                                                    <option key={verdi} value={verdi}>
                                                        {t(`kontrakt.${verdi}`)}
                                                    </option>
                                                ))}
                                            </Select>
                                        )}
                                    />
                                    {grunnNesteAar === 'ANNEN_GRUNN' && (
                                        <RHFBeskrivelse
                                            name="noeSomKanPaavirkeInntektenNesteAar.beskrivelse"
                                            label={t('kontrakt.endringBeskrivelse')}
                                            feilmelding={t('inntekt.feil.endringBeskrivelse')}
                                        />
                                    )}
                                </VStack>
                            )}
                        </VStack>
                    </VStack>
                </Box>
            )}
        </VStack>
    )
}

export const InntektSteg = () => {
    const { state } = useSoknadContext()
    const { path, tittel, neste, forrige } = useOutletContext<SoeknadStegContext>()

    return (
        <SoeknadSteg<InntektSkjema>
            key={path}
            tittel={tittel}
            shouldUnregister={false}
            defaultValues={{
                arbeidsinntekt: '',
                naeringsinntekt: '0',
                inntektFraUtland: '0',
                ...(erMellomOktoberogDesember()
                    ? {
                          arbeidsinntektNesteAar: '0',
                          naeringsinntektNesteAar: '0',
                          inntektFraUtlandNesteAar: '0',
                      }
                    : {}),
                ...state.skjema.inntekt,
            }}
            oppdaterSoeknad={(soeknad, data) => ({
                ...soeknad,
                aktivtSteg: path,
                skjema: { ...soeknad.skjema, inntekt: klargjoerInntekt(data) },
            })}
            neste={neste}
            forrige={forrige}
        >
            <Inntekt />
        </SoeknadSteg>
    )
}
