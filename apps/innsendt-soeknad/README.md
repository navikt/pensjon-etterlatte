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
| vedlegg  | Vedlegg lastet opp til en kladd. Fila ligger i bucketen som `vedlegg/{id}`. Ingen fnr. Filnavn bare til visning |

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

## Kjøre lokalt

`runLokalt` starter appen med søknads- og vedleggs-API-et, filkontroll, PDF-konvertering og Postgres. ClamAV, bucketen, Kafka, Unleash og innlogging er byttet ut med lokale fakes. Koden ligger i `src/test/kotlin/lokal` og kommer ikke med i appens jar.

```sh
export DOCKER_HOST=unix://$HOME/.docker/run/docker.sock TESTCONTAINERS_RYUK_DISABLED=true  # hvis Testcontainers ikke finner Docker
./gradlew :apps:innsendt-soeknad:runLokalt
```

| Variabel | Standard | Hva |
|---|---|---|
| `LOKAL_PORT` | `8080` | Port for appen og fakene |
| `LOKAL_DB_JDBC_URL` | Testcontainers (`postgres:18`) | Egen database, hvis data skal overleve en omstart |

Bucketen ligger i minnet, og ClamAV er en fake som finner virus i EICAR-testfila. Togglen for vedlegg er på. Tokens valideres ikke, og hvert token fra `/lokal/tokens` har et nytt syntetisk fødselsnummer (måned + 80).

Opplasting krever en kladd på samme bruker og kilde:

```sh
T=$(curl -s localhost:8080/lokal/tokens | jq -r .innbygger); K='kilde=utvidet-omstillingsstoenad-ui'
curl -s -X POST -H "Authorization: Bearer $T" -H 'Content-Type: application/json' -d '{}' "localhost:8080/api/kladd?$K"
curl -s -X POST -H "Authorization: Bearer $T" -F file=@studieplan.pdf "localhost:8080/api/vedlegg?$K&dokumenttype=UTDANNING"
curl -s -H "Authorization: Bearer $T" "localhost:8080/api/vedlegg?$K"
```

### Endepunkter for lokal testing

| Kall | Hva |
|---|---|
| `GET /lokal/tokens` | Usignert innbyggertoken med nytt syntetisk fødselsnummer |
| `GET /lokal/vedlegg/{soeknadId}` | Vedleggsradene på søknaden, også de som er markert for sletting. Uten filnavn |
| `POST /lokal/toggle?paa=false` | Slår av vedleggstogglen, så opplasting gir 404 |
| `POST /lokal/feil/clamav?antall=1` | De neste skanningene svarer 503 med `ERROR`, som når ClamAV er nede |
| `DELETE /lokal/feil` | Fjerner planlagte feil |
| `POST /lokal/tilstandsjobb` | Kjører `PubliserTilstandJobb` én gang |
| `GET /lokal/rapid`, `POST /lokal/rapid` | Meldingene appen har publisert. `POST` sender en melding til appens rivers |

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

Opplasting av vedlegg til kladden (fase 6, se `.github/utvidet-oms/vedlegg.md`). Finnes bare når `VEDLEGG_BUCKET` er satt, foreløpig bare i dev. Opplasting krever i tillegg Unleash-togglen `pensjon-etterlatte.innsendt-soeknad.forlenget-oms-vedlegg`, som er av som standard.

Alle endepunktene krever query param `kilde` og slår opp kladden på innlogget fnr og kilde. Vedlegg på andre kladder gir 404.

| Kall | Svar |
|---|---|
| `POST /api/vedlegg?kilde=…&dokumenttype=…`, multipart med feltet `file` | 201 `{ id, filnavn, dokumenttype, stoerrelse, antallSider }`. 400 med `kode` `FILTYPE`, `FOR_STOR`, `FOR_MANGE`, `FOR_MANGE_SIDER`, `KRYPTERT_PDF`, `UGYLDIG_FIL` eller `VIRUS`. 413 når fila er over grensen. 404 uten kladd eller når togglen er av. 409 når søknaden er sendt inn. 503 når virusskanningen feiler eller appen er opptatt |
| `GET /api/vedlegg?kilde=…` | Vedleggene på kladden, i den rekkefølgen de ble lastet opp |
| `DELETE /api/vedlegg/{id}?kilde=…` | 204. Vedlegget forsvinner fra lista med en gang og markeres `SKAL_SLETTES`. 409 når søknaden er sendt inn |

Fila kontrolleres fra innholdet (PDF, JPEG eller PNG), skannes med ClamAV v2 og lagres som PDF. Bilder tegnes om til PDF, så EXIF-data blir ikke med. Filnavn, fnr og filinnhold logges aldri.

Vedleggene er ikke koblet til innsendingen ennå. De blir ikke med søknaden, og ingenting slettes fra bucketen av appen. Livssyklusregelen på bucketen sletter filene etter 30 dager.

## Databasetilgang

[Les mer om databasetilgang i NAIS sin dokumentasjon.](https://doc.nais.io/persistence/postgres/#personal-database-access)
