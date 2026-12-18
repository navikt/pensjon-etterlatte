import { BodyShort, Button, Heading, Link, List, Page, VStack } from '@navikt/ds-react'

export default function SystemUtilgjengelig() {
    return (
        <Page>
            <Page.Block as="main" width="text" gutters>
                <VStack gap="space-64" paddingBlock="space-64 space-80" data-aksel-template="500-v4">
                    <VStack gap="space-48" align="start" lang="nb">
                        <div>
                            <Heading level="1" size="large" spacing>
                                Søknaden er midlertidig utilgjengelig
                            </Heading>
                            <VStack gap="space-24">
                                <BodyShort>
                                    Du kan ikke fylle ut søknaden akkurat nå. Dette skyldes ikke noe du gjorde.
                                </BodyShort>
                                <VStack gap="space-12">
                                    <BodyShort>Du kan prøve å</BodyShort>
                                    <List>
                                        <List.Item>
                                            vente noen minutter og{' '}
                                            <Link href={import.meta.env.BASE_URL}>åpne søknaden på nytt</Link>
                                        </List.Item>
                                        {window.history.length > 1 && (
                                            <List.Item>
                                                <Link
                                                    href="#"
                                                    onClick={(event) => {
                                                        event.preventDefault()
                                                        window.history.back()
                                                    }}
                                                >
                                                    gå tilbake til forrige side
                                                </Link>
                                            </List.Item>
                                        )}
                                    </List>
                                </VStack>
                                <BodyShort>
                                    Hvis du fortsatt ikke kommer inn på søknaden, kan du{' '}
                                    <Link href="https://www.nav.no/kontaktoss">kontakte oss</Link>.
                                </BodyShort>
                            </VStack>
                        </div>
                        <Button as="a" href="https://www.nav.no/minside">
                            Gå til Min side
                        </Button>
                    </VStack>

                    <div lang="en">
                        <Heading level="2" size="large" spacing>
                            The application is temporarily unavailable
                        </Heading>
                        <BodyShort spacing>
                            Wait a few minutes, then{' '}
                            <Link href={import.meta.env.BASE_URL}>open the application again</Link>.
                        </BodyShort>
                        <BodyShort>
                            If you still cannot open the application,{' '}
                            <Link href="https://www.nav.no/kontaktoss/en">contact us</Link>.
                        </BodyShort>
                    </div>
                </VStack>
            </Page.Block>
        </Page>
    )
}
