# pensjon-etterlatte

Monorepo for ny løsning for ytelser til etterlatte.

Hvordan appene henger sammen kan du se
her: [Arkitekturskisse - Confluence](https://confluence.adeo.no/display/TE/Arkitektur)

# Apper

[barnepensjon-ui](apps/barnepensjon-ui) \
Brukergrensesnittet for "Søknad om barnepensjon".

[etterlatte-node-server](apps/etterlatte-node-server) \
Felles node backend for søknadsdialogene (omstillingsstønad og barnepensjon).

[innsendt-soeknad](apps/innsendt-soeknad) \
Baksystemapplikasjon for håndtering av søknader (lagring, uthenting, sending, hente data fra pdl og kodeverk, m.m.).

[omstillingsstoenad-ui](apps/omstillingsstoenad-ui) \
Brukergrensesnittet for "Søknad om omstillingsstønad".

[utvidet-omstillingsstoenad-ui](apps/utvidet-omstillingsstoenad-ui) \
Brukergrensesnittet for "Søknad om utvidet omstillingsstønad".

Agenten `utvidet-oms` og [veikartet for utvidet omstillingsstønad](.github/utvidet-oms/veikart.md) ligger i dette repoet mens søknaden bygges. Start `copilot` fra reporoten, og velg agenten med `/agent`.

[selvbetjening-ui](apps/selvbetjening-ui) \
Brukergrenesnitt for selvbetjeningsløsningene til etterlatteytelsen

# Flyt

### Søknad mottatt

```mermaid
flowchart LR

classDef app fill:#ffeccc,color:#000,stroke:#c77300
classDef river fill:#88AACC,color:#000,stroke:#335577
classDef db fill:#ccc,color:#000,stroke:#777
classDef text fill:none,color:#ddd

barnepensjon-ui --> innsendt-soeknad
omstillingsstonad-ui --> innsendt-soeknad
utvidet-omstillingsstonad-ui --> innsendt-soeknad
selvbetjening-ui --> selvbetjening-backend

selvbetjening-backend --> pdl
selvbetjening-backend <--> selvbetjening-backend-v2[(selvbetjening <br/> database)]
selvbetjening-backend <-.-> etterlatte-behandling-kafka

innsendt-soeknad <-.-> etterlatte-behandling-kafka
etterlatte-behandling-kafka --> etterlatte-behandling

innsendt-soeknad --> pdl
innsendt-soeknad --> kodeverk
innsendt-soeknad <--> innsendt-soeknad-v2[(soeknad <br/> database)]

subgraph frontend["Søknadsdialog"]
    barnepensjon-ui:::app
    omstillingsstonad-ui:::app
    innsendt-soeknad:::app
    innsendt-soeknad-v2:::db
end

subgraph selvbetjening["Selvbetjening"]
    selvbetjening-ui:::app
    selvbetjening-backend:::app
    selvbetjening-backend-v2:::db
end

subgraph gjenny["Gjenny"]
    etterlatte-behandling-kafka:::river
    etterlatte-behandling:::app
end

subgraph ekstern["Nav felles"]
    kodeverk
    pdl
end
```

# Kom i gang

Noen avhengigheter i prosjektet ligger i Github Package Registry som krever autentisering. Det enkleste er å lage
en [PAT (Personal Access Token)](https://github.com/settings/tokens).

1. [Opprett PAT her](https://github.com/settings/tokens). I tilfelle lenken ikke fungerer går man
   til `Github -> Settings -> Developer settings -> Personal access tokens`
2. Huk av `read:packages`. Ikke legg til flere scopes enn nødvendig.
3. Autoriser navikt-organisasjonen for SSO ved å velge "Configure SSO" på tokenet
4. Tokenet legges i `.zshrc` med `export GITHUB_TOKEN=<token>`

For å bygge `innsendt-soeknad` må tokenet også ha lesetilgang til pakkene i `navikt/efterlatte-prosessering`.
Sett `READER_TOKEN` hvis du bruker et eget token for disse pakkene. Ellers bruker Gradle `GITHUB_TOKEN`.

# Felles apper

Alle apper som er felles for Team Etterlatte ligger
i [etterlatte-pensjon-felles](https://github.com/navikt/pensjon-etterlatte-felles).

# Kafka / Rapids & Rivers

Topic.yaml-filer er flyttet til [etterlatte-pensjon-felles](https://github.com/navikt/pensjon-etterlatte-felles).

# Bygg og deploy

En app bygges og deployes automatisk når en endring legges til i `main`.

For å trigge **manuell deploy** kan du gå til `Actions -> (velg workflow) -> Run workflow from <branch>`

# Henvendelser

Spørsmål knyttet til koden eller prosjektet kan stilles som issues her på GitHub.

## For Nav-ansatte

Interne henvendelser kan sendes via Slack i kanalen #team-etterlatte.
