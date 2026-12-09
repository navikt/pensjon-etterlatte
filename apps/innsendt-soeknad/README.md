# innsendt-soeknad

## Om tjenesten

Appen **innsendt-soeknad** lagrer data tilknyttet søknader. Søknader lagres som kladd mens brukeren jobber med den.\
Ved innsending av søknad blir den konvertert til vanlig søknad og videresendt 
[etterlatte-gyldig-soeknad](https://github.com/navikt/pensjon-etterlatte-saksbehandling/tree/main/apps/etterlatte-gyldig-soeknad)



### Tabeller

| Navn     | Beskrivelse                                                                      |
|----------|----------------------------------------------------------------------------------|
| hendelse | Alle hendelser/endringer på søknaden                                             |
| innhold  | Søknadens innhold. **OBS:** Innhold slettes så fort søknad får status `ARKIVERT` |
| soeknad  | Holder på søknad ID, type og kilde                                               |
| status   | Tabell som inneholder alle gyldige statuser. Brukes som FK av `hendelse`         |
| soeknad_mottak | Fremdrift for søknader i prosesseringsløpet: sak, journalpost og oppgave. Ingen fnr |
| prosessering_task, prosessering_task_hendelse | Tasks og historikk for [efterlatte-prosessering](https://github.com/navikt/efterlatte-prosessering) |
| vedlegg | Vedlegg lastet opp til en kladd. Fila ligger i bucketen som `vedlegg/{id}`. Ingen fnr. Filnavn bare til visning |

### Mottaksflyt

Ved ferdigstilling lagres `soeknad.mottaksflyt` én gang, og den kan ikke endres:

- `KAFKA`: dagens løp. Søknaden publiseres som `soeknad_innsendt` og kvitteres av Gjenny. Søknader uten verdi er ferdigstilt før feltet fantes og hører hit.
- `PROSESSERING`: bare utvidet omstillingsstønad, og bare når `SOEKNAD_MOTTAK_PROSESSERING=aktivert` (dev) og Unleash-togglen `pensjon-etterlatte.innsendt-soeknad.utvidet-oms-mottak-prosessering` er på. Søknaden, mottaksdata og første task lagres i samme transaksjon. Tasks henter journalføringskontekst fra Gjenny, journalfører, overleverer til Gjenny og setter til slutt `ARKIVERT`. Feil gir retry og `STOPPET`, aldri Kafka-løpet.

Tasks styres fra [efterlatte-verktoy](https://github.com/navikt/efterlatte-verktoy) via `/api/prosessering/task`, som krever personlig Entra ID-token med operatørgruppen. Se [prosessering.md](../../.github/utvidet-oms/prosessering.md).

### Status på søknad

Flyten mellom de forskjellige statusene går i følgende rekkefølge:

| No. | Status            | Beskrivelse                                                        |
|-----|-------------------|--------------------------------------------------------------------|
| 1   | `LAGRETKLADD`     | Indikerer at søknaden foreløpig er under arbeid.                   |
| 2   | `FERDIGSTILT`     | Søknad er innsendt av bruker og klar for å publiseres på Kafka.    |
| 3   | `SENDT`           | Søknaden er publisert på Kafka og avventer arkivering.             |
| 4   | `ARKIVERT`        | Søknaden er arkivert OK.                                           |
| 5   | `ARKIVERINGSFEIL` | En feil oppsto ved arkivering.                                     |
| -   | `KONVERTERT`      | Indikerer kladd som konverteres når noen sender på vegne av andre. |
| -   | `SLETTET`         | Bruker har selv slettet søkaden sin.                               |
| -   | `UTGAATT`         | Kladd har blitt automatisk slettet                                 |

## Kjøre søknadsmottaket lokalt

`runLokalt` starter appen med ekte mottakskjede, motor, admin-API og Postgres. Gjenny (etterlatte-api), dokarkiv, Kafka, Unleash og innlogging er byttet ut med lokale fakes. Koden ligger i `src/test/kotlin/lokal` og kommer ikke med i appens jar.

```sh
export DOCKER_HOST=unix://$HOME/.docker/run/docker.sock TESTCONTAINERS_RYUK_DISABLED=true  # hvis Testcontainers ikke finner Docker
./gradlew :apps:innsendt-soeknad:runLokalt
```

| Variabel | Standard | Hva |
|---|---|---|
| `LOKAL_PORT` | `8080` | Port for appen og fakene |
| `PDFGENRS_URL` | fake | F.eks. `http://localhost:8082/api/v1/genpdf` for ekte ey-pdfgenrs |
| `LOKAL_DB_JDBC_URL` | Testcontainers (`postgres:18`) | Egen database, hvis data skal overleve en omstart |

Lokalt er togglen for prosesseringsløpet på. Retry går på sekunder i stedet for minutter: seks forsøk, og `STOPPET` etter rundt ett minutt. Søknadene får syntetiske fødselsnumre (måned + 80).

### Endepunkter for lokal testing

| Kall | Hva |
|---|---|
| `POST /lokal/soeknad?type=UTVIDET_OMSTILLINGSSTOENAD` | Sender inn en søknad fra testfixturen. `OMSTILLINGSSTOENAD` og `BARNEPENSJON` går til Kafka-løpet |
| `GET /lokal/soeknad/{id}` | Mottaksflyt, hendelser, om innholdet finnes, mottaksdata og tasks |
| `POST /lokal/toggle?paa=false` | Slår av prosesseringsløpet for nye søknader |
| `POST /lokal/feil/{system}?antall=6&status=503&taptSvar=false` | Planlagt feil i `gjenny-kontekst`, `gjenny-overlevering`, `dokarkiv`, `pdfgen` eller `clamav`. `taptSvar=true` utfører effekten før feilen |
| `DELETE /lokal/feil` | Fjerner planlagte feil |
| `POST /lokal/ukjent-bruker?paa=true` | Gjenny-faken svarer med ukjent bruker |
| `POST /lokal/tilstandsjobb` | Kjører `PubliserTilstandJobb` én gang: sletter arkivert innhold og publiserer Kafka-søknader som er over ett minutt gamle |
| `POST /lokal/vedlegg/opprydding` | Kjører `VedleggOppryddingJobb` én gang: sletter vedlegg med `SKAL_SLETTES` fra bucketen og tabellen |
| `GET /lokal/rapid`, `POST /lokal/rapid` | Meldingene appen har publisert. `POST` sender en melding til appens rivers |
| `GET /lokal/tokens` | Usignerte tokens for operatør, operatør uten rolle og innbygger |
| `GET /fake/status` | Saker, journalposter og oppgaver i fakene |
| `GET /fake/dokarkiv/{journalpostId}/pdf` | Arkiv-PDF-en som ble journalført |

Admin-API-et ligger på `/api/prosessering/task` og krever operatørtoken: `curl -H "Authorization: Bearer <operatoer>" localhost:8080/api/prosessering/task/status-oversikt`.

### Vedlegg lokalt

Bucketen ligger i minnet, og ClamAV er en fake som finner virus i EICAR-testfila. Togglen for vedlegg er på. Opplasting krever en kladd på samme bruker og kilde:

```sh
T=<innbygger fra /lokal/tokens>; K='kilde=utvidet-omstillingsstoenad-ui'
curl -s -X POST -H "Authorization: Bearer $T" -H 'Content-Type: application/json' -d '{}' "localhost:8080/api/kladd?$K"
curl -s -X POST -H "Authorization: Bearer $T" -F file=@studieplan.pdf "localhost:8080/api/vedlegg?$K&dokumenttype=UTDANNING"
curl -s -H "Authorization: Bearer $T" "localhost:8080/api/vedlegg?$K"
```

### Med ekte PDF og dashboard

ey-pdfgenrs fra pensjon-etterlatte-felles på port 8082 (`apps/ey-pdfgenrs/run_development.sh`). Uten `docker build` kan basisimaget kjøres med malene montert:

```sh
cd ../pensjon-etterlatte-felles/apps/ey-pdfgenrs
docker run --rm -p 8082:8080 -v "$PWD/templates:/app/templates:ro" -v "$PWD/lib:/app/lib:ro" \
  -v "$PWD/fonts:/app/fonts:ro" -v "$PWD/resources:/app/resources:ro" ghcr.io/navikt/pdfgenrs:1.0.43
```

efterlatte-verktoy mot den lokale appen. Tokenet hentes fra `/lokal/tokens`:

```sh
VERKTOY_MODUS=proxy VERKTOY_MILJO=lokal INNSENDT_SOEKNAD_BASE_URL=http://localhost:8080 \
  VERKTOY_LOKAL_OBO_TOKEN=<operatoer> npm run dev
```

## API (endepunkter)

Appens API håndterer mottak og

### Søknad

```http 
POST /api/soeknad
```

Endepunktet forventer **body** i form av objektet `InnsendtSoeknad`.
Se [pensjon-etterlatte-libs](https://github.com/navikt/pensjon-etterlatte-libs).

### Kladd

Endepunkter tilknyttet henting og lagring av kladd. \
En søknad regnes som kladd når den har status `LAGRETKLADD`.

#### Lagre kladd

```http
POST /api/kladd
```

Uthenting av kladd krever `body` og query param `kilde` (`barnepensjon-ui`, `omstillingsstoenad-ui` eller `utvidet-omstillingsstoenad-ui`). \
Kreves kun at body er i form av JSON.

#### Hent kladd

```http
GET /api/kladd
```

Uthenting av kladd krever query param `kilde` (`barnepensjon-ui`, `omstillingsstoenad-ui` eller `utvidet-omstillingsstoenad-ui`).
Sjekker om det finnes søknad lagret på innlogget fnr og kilde. Returnerer kladd hvis funnet,
og 404 hvis ikke.

#### Slett kladd

```http
DELETE /api/kladd
```

Sletting av kladd krever query param `kilde` (`barnepensjon-ui`, `omstillingsstoenad-ui` eller `utvidet-omstillingsstoenad-ui`).
Søknaden blir så slettet (hvis den finnes) basert på innlogget fnr og kilde.

### Vedlegg

Opplasting av vedlegg til kladden (fase 6, se `.github/utvidet-oms/vedlegg.md`). Finnes bare når `VEDLEGG_BUCKET` er satt og søknadsmottaket med prosessering er aktivert, foreløpig bare i dev. Opplasting krever i tillegg Unleash-togglen `pensjon-etterlatte.innsendt-soeknad.forlenget-oms-vedlegg`.

Alle endepunktene krever query param `kilde` og slår opp kladden på innlogget fnr og kilde. Vedlegg på andre kladder gir 404.

| Kall | Svar |
|---|---|
| `POST /api/vedlegg?kilde=…&dokumenttype=…`, multipart med feltet `file` | 201 `{ id, filnavn, dokumenttype, stoerrelse, antallSider }`. 400 med `kode` `FILTYPE`, `FOR_STOR`, `FOR_MANGE`, `FOR_MANGE_SIDER`, `KRYPTERT_PDF`, `UGYLDIG_FIL` eller `VIRUS`. 413 når fila er over grensen. 404 uten kladd eller når togglen er av. 409 når søknaden er sendt inn. 503 når virusskanningen feiler eller appen er opptatt |
| `GET /api/vedlegg?kilde=…` | Vedleggene på kladden, i den rekkefølgen de ble lastet opp |
| `DELETE /api/vedlegg/{id}?kilde=…` | 204. Vedlegget forsvinner fra lista med en gang og slettes senere. 409 når søknaden er sendt inn |

Fila kontrolleres fra innholdet (PDF, JPEG eller PNG), skannes med ClamAV v2 og lagres som PDF. Bilder blir PDF uten EXIF-data, og JPEG roteres etter EXIF-orienteringen. Filnavn, fnr og filinnhold logges aldri.

Ved `POST /api/soeknad` blir alle vedlegg på kladden med. De blir `INNSENDT` i samme transaksjon som ferdigstillingen, og søknaden får mottaksflyt `PROSESSERING` uavhengig av mottakstogglen. Søknaden avvises med 422 og `kode` `VEDLEGG_MOTTAK_AV` når prosesseringsløpet ikke er aktivert, og med `VEDLEGG_IKKE_STOETTET` for andre søknadstyper enn utvidet omstillingsstønad eller når innsender ikke er søker. Kladden og vedleggene står da urørt.

Når kladden slettes, konverteres eller utløper, får vedleggene status `SKAL_SLETTES` i samme transaksjon. Opplasting regnes som aktivitet på kladden. `VedleggOppryddingJobb` kjører på leader hvert femte minutt og sletter først objektet i bucketen og så raden. Metrikkene `etterlatte_vedlegg_skal_slettes` og `etterlatte_vedlegg_skal_slettes_eldste_sekunder` viser hvor mange som venter og hvor lenge den eldste har ventet. Innsendte vedlegg slettes ikke før mottaket har markert dem (6.6).

## Databasetilgang

[Les mer om databasetilgang i NAIS sin dokumentasjon.](https://doc.nais.io/persistence/postgres/#personal-database-access)
