# Vedlegg i søknaden om utvidet omstillingsstønad

Teknisk vurdering og plan for Å4 og fase 6 i [veikartet](veikart.md). Planen er et forslag fra 2026-12-09 og er ikke besluttet. Når teamet har valgt løsning, flyttes valgene til [`beslutninger.md`](beslutninger.md) som B-punkter.

## Anbefaling

Bruker laster opp vedlegg i steg 6. `innsendt-soeknad` tar imot fila, kontrollerer og virusskanner den med ClamAV, gjør den om til PDF og lagrer den i en egen GCS-bucket. Vedlegget knyttes til kladden (samme `soeknad.id`) fra første opplasting. Ved innsending låses vedleggene til søknaden. T2 legger dem i samme journalpost som søknaden. Når mottaket er fullført, sletter appen filene.

- Vi lager egen lagring i innsendt-soeknad og bruker ikke `familie-dokument`. Begrunnelsen står under [Alternativer](#alternativer).
- Mottaksflyten må være `PROSESSERING` når søknaden har vedlegg. Kafka-løpet og `NySoeknadRiver` får aldri vedlegg.
- Løsningen er generell: tabell, API, kontrakttype og node-proxy er ikke bundet til utvidet OMS. Bare dokumenttypene og UI-steget er spesifikke.

```text
UI (Aksel FileUpload)
  └─ node-server: egen strømmende proxy for multipart, TokenX
       └─ innsendt-soeknad  POST /api/vedlegg
            1. finn kladd for (fnr fra token, kilde), ellers 404
            2. sjekk grenser og filtype fra innholdet (magic bytes)
            3. ClamAV v2, fail closed
            4. bilde → PDF (fjerner EXIF), sjekk PDF (ikke kryptert, lesbar)
            5. lagre objekt i bucket, deretter rad i vedlegg (LAGRET)
            ← { id, filnavn, stoerrelse, antallSider }

POST /api/soeknad (én transaksjon, som i dag + vedlegg):
  referanser i søknaden → INNSENDT, resten av søknadens vedlegg → SKAL_SLETTES
  krever mottaksflyt PROSESSERING

T2 SoeknadJournalfoer: søknads-PDF + ett dokument per vedlegg i samme journalpost
T4 SoeknadFullfoerMottak: ARKIVERT + FULLFØRT + vedlegg → SKAL_SLETTES
VedleggOppryddingJobb (leader): sletter objekt i bucket, deretter rad
```

## Slik gjør Enslig forsørger det

Kartlagt fra `origin/main` 2026-12-09: familie-ef-soknad-frontend `f952331c`, familie-ef-soknad-api `3692c89`, familie-ef-mottak `18198e20` og navikt/familie-dokument (siste push 2026-12-07).

1. Frontend laster opp én og én fil (PNG, JPG, PDF, maks 10 MB) via sin Express-server til `familie-dokument`, med TokenX-audience `familie-dokument`.
2. `familie-dokument` sjekker størrelsen, skanner med ClamAV (`PUT http://clamav.nais-system/scan`, v1), gjør bilder om til PDF, flater ut PDF-er og lagrer fila kryptert i bucketen `familie-dokument`. Objektnøkkelen er `hash(fnr + salt)_uuid`.
3. Søknaden inneholder bare `dokumentId`, navn og dokumentasjonsbehov. soknad-api sender den videre til mottak.
4. Mottak henter hver fil synkront fra `familie-dokument` med brukerens token, krypterer den på nytt med AES/CBC og lagrer den som `BYTEA` i tabellen `vedlegg`.
5. En task journalfører søknaden med ett dokument per vedlegg via familie-integrasjoner.
6. En nattlig jobb sletter vedlegg fra journalførte søknader etter 3 måneder. Bucketen har `lifecycleCondition.age: 2`, og `familie-dokument` har ikke implementert sletting.

Dette tar vi med oss:

- Filer går ikke gjennom fagsystemet. Søknaden bærer bare referanser.
- Bilder blir PDF før journalføring.
- Ett dokument per vedlegg i journalposten, ikke én sammenslått PDF.
- Vedlegg kan ikke gjenbrukes på tvers av søknader.
- Bucketen har livssyklusregel som sikkerhetsnett.

Dette gjør vi annerledes:

- `familie-dokument` bruker AES-GCM med nøkkel avledet fra fnr og fnr som IV. Alle filer fra samme bruker får da samme nøkkel og nonce. Det bryter kravet til GCM om unik nonce og svekker både konfidensialitet og integritet. Vi kopierer ikke dette.
- ClamAV v1 `/scan` svarer `200 OK` hvis daemonen lukker uten svar ([Nais-dokumentasjonen](https://doc.nais.io/services/antivirus/)). Vi bruker `/api/v2/scan`, som svarer 503 ved feil, og avviser fila da.
- EF lagrer filene to ganger (bucket og Postgres) og rydder aldri søknader som ikke er journalført. Vi lagrer én gang og sletter når mottaket er fullført.
- `familie-dokument` henter salt og passphrase fra Vault. Vi bruker Nais-secrets.

## Alternativer

| Alternativ | Vurdering |
|---|---|
| **A. Egen bucket i innsendt-soeknad (anbefalt)** | Passer B12: appen har allerede søknaden, mottaksstatusen og task-kjeden. Vi styrer sletting, grenser og logging selv. Krever bucket, ClamAV-tilgang og mer minne. |
| B. Gjenbruke `familie-dokument` | Brukes av mange team, også `gjenlevende-bs-sak` i namespace `etterlatte`. Men fila kan bare leses med brukerens token, fordi nøkkel og mappe kommer fra fnr i tokenet. Task-kjeden vår kjører uten bruker. Vi måtte da kopiert alle filer til egen lagring ved innsending, og hadde fått to lagringssteder. Teamfamilie eier appen, vi kan ikke slette filer og kryptosvakheten over gjelder. |
| C. Filene som `BYTEA` i Postgres | Enklest å holde konsistent, fordi fil og task-status kan skrives i samme transaksjon. Men databasen og backupene vokser med personopplysninger i filer, og BP og OMS har langt flere søknader. Teamet vil ha bucket, og det er vanlig praksis i Nav (EF, BAKS, tilleggsstønader). |
| D. Fyllut/sendinn (`innsending-api`) | Navs felles løsning for skjema med vedlegg. Krever at søknaden og kontrakten vår passer inn i deres modell. Ikke aktuelt nå. |

Om innsendt-soeknad som mottaksapp: Filhåndtering gir appen mer brukertrafikk, større requester og tyngre CPU-arbeid. Vi begrenser det med grenser per fil og søknad og med en semafor for samtidig behandling. Hvis lasten fra BP og OMS senere blir stor, kan vi deploye samme kode som en egen Nais-app for opplasting uten å endre kontrakten.

## Lagring

### Bucket

- Én bucket per miljø, eid av innsendt-soeknad. Navnet må være globalt unikt, for eksempel `etterlatte-innsendt-soeknad-vedlegg-dev` og `-prod`.
- `publicAccessPrevention: true` og `cascadingDelete: false`. Nais skrur på uniform bucket-level access, og appen får tilgang via workload identity.
- Ikke sett `retentionPeriodDays`. Den hindrer sletting før perioden er ute, og da kan vi ikke slette når mottaket er fullført.
- `lifecycleCondition.age: 30` er et sikkerhetsnett for objekter appen ikke har slettet. Regelen gjelder alle objekter, også innsendte vedlegg i et mottak som har stått stille i 30 dager. Derfor trengs alarmen i [Observerbarhet](#observerbarhet) (Å18).
- Objektnavnet er `vedlegg/{uuid}`. Det inneholder ikke fnr, søknads-id eller filnavn.

### Tabell (V13)

```sql
CREATE TABLE vedlegg (
    id              UUID PRIMARY KEY,
    soeknad_id      BIGINT      NOT NULL REFERENCES soeknad (id),
    status          TEXT        NOT NULL CHECK (status IN ('LAGRET', 'INNSENDT', 'SKAL_SLETTES')),
    dokumenttype    TEXT        NOT NULL,
    filnavn         TEXT        NOT NULL, -- renset og avkortet, bare til visning for bruker
    stoerrelse      INT         NOT NULL,
    antall_sider    INT         NOT NULL,
    sha256          TEXT        NOT NULL,
    noekkel_id      TEXT,                 -- hvis vi krypterer i appen (Å16)
    opprettet       TIMESTAMPTZ NOT NULL DEFAULT now(),
    innsendt        TIMESTAMPTZ,
    skal_slettes    TIMESTAMPTZ
);
CREATE INDEX vedlegg_soeknad_idx ON vedlegg (soeknad_id);
CREATE INDEX vedlegg_skal_slettes_idx ON vedlegg (skal_slettes) WHERE status = 'SKAL_SLETTES';
```

`id` er både vedleggs-id og objektnavn. V12 ligger i `db/gcp`, så neste ledige nummer er V13. Husk grants i `db/gcp` hvis `cloudsqliamuser` skal lese tabellen.

Rekkefølgen ved opplasting er objekt først, deretter rad. Feiler raden, blir objektet liggende uten rad til livssyklusregelen tar det. Det er bedre enn en rad som peker på et objekt som ikke finnes.

### Kryptering

GCS krypterer alt i hvile med Googles nøkler. Teammedlemmer med tilgang til GCP-prosjektet kan likevel lese objektene. Vi anbefaler derfor kryptering i appen:

- AES-256-GCM med tilfeldig 96-bits nonce per objekt, lagret foran chifferteksten
- nøkkel i en Nais-secret, med `noekkel_id` på raden så vi kan rotere
- ingen nøkkel avledet fra fnr

Endelig valg tas i ROS-en (Å16).

## Virusskanning og filkontroll

All kontroll skjer i innsendt-soeknad før noe lagres. Vi stoler ikke på filendelse eller `Content-Type` fra nettleseren.

1. Avvis med 413 hvis `Content-Length` er over grensen. Les multipart med Ktors `receiveMultipart(formFieldLimit = …)`, slik at grensen også gjelder når headeren mangler.
2. Finn filtype fra innholdet (magic bytes). Godta PDF, JPEG og PNG.
3. Skann med `PUT http://clamav.nais-system/api/v2/scan`. Bare `result: OK` godtas. `FOUND` gir 400 med koden `VIRUS`. `ERROR`, 503 og timeout gir 503, og bruker kan prøve igjen. Timeout på klienten bør være litt over ClamAVs frist på 90 sekunder.
4. Konverter med PDFBox:
   - Bilder dekodes, skaleres ned ved behov og legges på en PDF-side. Det fjerner EXIF-data som GPS-posisjon.
   - PDF-er må kunne åpnes og ikke være krypterte eller passordbeskyttet. Vi fjerner JavaScript, innebygde filer og XFA-skjema.
   - Grense på antall sider.
5. Lagre resultatet (PDF) og regn ut `sha256` av det vi lagrer.

Konverteringen skjer ved opplasting, så bruker får beskjed med en gang hvis fila ikke kan brukes. Vi lagrer bare PDF-en, ikke originalen.

En semafor begrenser hvor mange filer én pod behandler samtidig, for eksempel 2. Det holder minnebruken nede.

### Grenser (forslag, Å17)

| Grense | Forslag | Hvorfor |
|---|---|---|
| Per fil | 10 MB | Som EF. Dekker telefonbilder og skannede dokumenter. |
| Antall per søknad | 10 | Hindrer misbruk. Utvidet OMS trenger sjelden mer enn 1–3. |
| Totalt per søknad | 30 MB | Journalposten sendes som én JSON-request med base64 (cirka 40 MB). Må stemme med grensen i dokarkiv (Å15). |
| Sider per PDF | 50 | Begrenser CPU og minne i PDFBox. |

## Auth og eierskap

- Samme auth som kladden: ID-porten i UI, TokenX fra node-serveren, `pid` gir fnr i innsendt-soeknad.
- Alle vedleggs-endpoints slår opp kladden på fnr og `kilde`, akkurat som `GET /api/kladd`. Vedlegget må høre til den kladden. Ellers svarer vi 404, ikke 403, så ingen kan prøve seg fram til andres vedleggs-id-er.
- Opplasting krever en kladd med status `LAGRETKLADD`. UI lagrer kladden ved stegbytte, så den finnes når bruker kommer til steg 6.
- `POST /api/soeknad` godtar bare vedleggs-id-er som hører til søknaden som ferdigstilles og har status `LAGRET`.
- Første versjon har ikke endpoint for å laste ned fila. Oppsummeringen viser bare filnavn. Det gir en mindre angrepsflate.

### Endpoints i innsendt-soeknad

| Endpoint | Svar |
|---|---|
| `POST /api/vedlegg?kilde=…&dokumenttype=…` (multipart, felt `file`) | 201 `{ id, filnavn, stoerrelse, antallSider }`. 400 med kode `FILTYPE`, `FOR_STOR`, `KRYPTERT_PDF`, `UGYLDIG_FIL`, `FOR_MANGE` eller `VIRUS`. 404 uten kladd. 503 når skanningen feiler. |
| `GET /api/vedlegg?kilde=…` | Metadata for vedleggene på kladden. UI bruker dette når kladden lastes, fordi vedlegg kan være slettet siden sist. |
| `DELETE /api/vedlegg/{id}?kilde=…` | 204. Raden får `SKAL_SLETTES` og forsvinner fra lista med en gang. |

## Node-server og ingress

Dagens proxy sender bare JSON (`JSON.stringify(req.body)`) og leser svaret som tekst. `parser.json()` har standardgrensen 100 kB. Opplasting trenger en egen handler:

- registreres før den generelle proxyen, for eksempel på `POST {basePath}/api/api/vedlegg`
- avviser med 413 hvis `content-length` er over grensen, og 415 hvis det ikke er `multipart/form-data`
- validerer ID-porten-token og bytter til TokenX som i `proxy.ts`
- strømmer requesten videre uendret med `content-type` og `content-length` (Node `fetch` med `duplex: 'half'`, eller `node-fetch` med strøm som body)
- sender bare med headerne som trengs, ikke `...req.headers`

`GET` og `DELETE` går gjennom dagens proxy.

UI-appen trenger ingress-annotasjoner, som i EF:

```yaml
metadata:
  annotations:
    nginx.ingress.kubernetes.io/proxy-body-size: "12M"
    nginx.ingress.kubernetes.io/proxy-read-timeout: "120"
```

Sjekk i dev at Wonderwall-sidecaren slipper gjennom requester av denne størrelsen.

## Kontrakt (felles)

En felles type i `innsendtsoeknad.common`, slik at BP og OMS kan bruke den senere:

```kotlin
data class VedleggReferanse(
    val id: UUID,
    val dokumenttype: Dokumenttype,
)

enum class Dokumenttype { UTDANNING, ARBEIDSRETTET_TILTAK, ANNET }
```

`UtvidetOmstillingsstoenad` får `vedlegg: List<VedleggReferanse> = emptyList()`. Gamle søknader uten feltet kan da fortsatt leses. Om bruker skal kunne svare «sender senere» eller «har sendt før», avhenger av Å14.

Filnavn og størrelse er ikke med i kontrakten. Innsendt-soeknad henter dem fra tabellen og stoler ikke på det klienten sender. PDF-malen `utvidet_omstillingsstoenad_v1` i ey-pdfgenrs får en seksjon «Dokumenter» som lister dokumenttype og filnavn. Den må tåle at lista er tom.

## Journalføring

T2 bygger i dag én `JournalpostDokument` med `ArkivPDF` og `OriginalJson`. Med vedlegg blir det slik:

- `dokumenter[0]` er søknaden, som i dag.
- `dokumenter[1..n]` er ett vedlegg hver, i den rekkefølgen bruker lastet dem opp. Hvert har én variant (`ARKIV`, filtype PDF) og tittel fra dokumenttypen, for eksempel «Dokumentasjon av utdanning». Filnavnet brukes ikke som tittel, siden det kan inneholde personopplysninger.
- `JournalpostDokument` må få `brevkode` og `dokumentKategori` som parametere i stedet for hardkodet `"XX.YY-ZZ"` og `"SOK"`. Riktige koder for søknaden og vedleggene avklares med arkiv og fag (Å15).
- T2 leser filene fra bucketen. Lesing kan gjentas, så retry og `409` med `eksternReferanseId` virker som før.
- Gjenny trenger ingen endring. T3 sender allerede alle `dokumentInfoIder`, og saksbehandler ser vedleggene i journalposten.

Ukjent bruker følger dagens regel: T2 journalfører uten bruker og sak, med vedleggene.

## Sletting

Alle slettestier setter bare `status = 'SKAL_SLETTES'` og `skal_slettes = now()` i databasetransaksjonen. `VedleggOppryddingJobb` kjører på leader, sletter objektet i bucketen og deretter raden. Sletting i GCS kan gjentas uten skade, så jobben tåler å stoppe midt i.

| Hendelse | Hva skjer | Hvor |
|---|---|---|
| Bruker fjerner en fil | `SKAL_SLETTES` med en gang | `DELETE /api/vedlegg/{id}` |
| Bruker sletter kladden | alle vedlegg på søknaden `SKAL_SLETTES` | samme transaksjon som `DELETE /api/kladd` |
| Kladden utløper (72 timer uten aktivitet) | alle vedlegg `SKAL_SLETTES` | `SLETT_UTGAATTE_KLADDER`. Opplasting regnes som aktivitet. |
| Fil er lastet opp, men ikke med i innsendt søknad | `SKAL_SLETTES` | samme transaksjon som `POST /api/soeknad` |
| Mottaket er fullført | alle vedlegg `SKAL_SLETTES` | T4, sammen med `ARKIVERT` og `FULLFØRT` |
| Mottaket har stoppet | vedleggene blir liggende, alarm går | operatør følger opp i efterlatte-verktoy (Å10, Å18) |
| Objekt uten rad | slettes etter 30 dager | livssyklusregel i bucketen |

Vi sletter aldri vedlegg fra en innsendt søknad før de er journalført. Søknaden er da mottatt av Nav, og vedleggene er en del av den.

GCS har myk sletting (soft delete) med 7 dagers oppbevaring som standard for nye buckets. Sjekk hva Nais setter, og ta det med i ROS-en (Å16).

## Personvern og sikkerhet

- **PVK:** Behandlingen for innsendt-soeknad må oppdateres. Vi ber om studie- og tiltaksdokumentasjon, men bruker kan laste opp hva som helst, også helseopplysninger (artikkel 9). UI-teksten skal si hva vi trenger, og at bruker ikke skal sende mer.
- **ROS:** Ny risiko i TryggNok for opplasting (skadelig fil, tjenestenekt, feil eier, data som blir liggende). Tiltakene er i denne planen.
- **Lagringstid:** Fra opplasting til mottaket er fullført. Normalt er det minutter etter innsending, ellers maks 72 timer for kladder. Langtidslagringen er journalposten i Joark.
- **Logging:** Aldri fnr, filnavn eller filinnhold. Logg `vedleggId`, `soeknadId`, størrelse, filtype og resultat. Unntaksmeldinger skal heller ikke inneholde dette, siden biblioteket lagrer stacktrace i `prosessering_task_hendelse`.
- **Dataminimering:** Bilder mister EXIF når de blir PDF.
- **Tilgjengelighet:** Aksel `FileUpload` (`Dropzone`, `Item`) virker med tastatur og skjermleser og lar mobilbrukere ta bilde direkte.

## Nais

Endringer i `apps/innsendt-soeknad/.nais/dev.yaml` (prod tilsvarende ved lansering):

```yaml
spec:
  gcp:
    buckets:
      - name: etterlatte-innsendt-soeknad-vedlegg-dev
        cascadingDelete: false
        publicAccessPrevention: true
        lifecycleCondition:
          age: 30
          withState: ANY
  resources:
    requests:
      cpu: 50m
      memory: 512Mi
    limits:
      memory: 1Gi
  env:
    - name: VEDLEGG_BUCKET
      value: etterlatte-innsendt-soeknad-vedlegg-dev
    - name: CLAMAV_URL
      value: http://clamav.nais-system/api/v2/scan
  envFrom:
    - secret: innsendt-soeknad-vedlegg-noekkel # hvis Å16 gir kryptering i appen
  accessPolicy:
    outbound:
      rules:
        - application: clamav
          namespace: nais-system
```

Prod kjører i dag med én replika og 320Mi minne. Synkron skanning på opptil 90 sekunder og PDF-konvertering tåler ikke det. Øk til minst 2 replikaer før vedlegg aktiveres i prod. Kontroller først at prosesseringsmotoren og jobbene tåler flere pods (leader election finnes allerede).

UI-appen får annotasjonene fra [Node-server og ingress](#node-server-og-ingress).

## Gjenbruk for BP og OMS

| Del | Generell? | Hva trengs for BP og OMS |
|---|---|---|
| Tabell, bucket, endpoints, skanning, sletting | Ja | Ingenting |
| Node-proxy | Ja, node-serveren er felles | Ingress-annotasjoner i UI-appen |
| `VedleggReferanse` | Ja | Feltet i `Barnepensjon` og `Omstillingsstoenad`, og nye dokumenttyper |
| Journalføring | Ja, i T2 | BP og OMS må over på prosesseringsløpet (B10, B12) |
| UI-steg | Nei (B1) | Kopier komponenten, eller lag en felles pakke når andre søknad trenger den |

## Arbeidspakker (fase 6)

| # | Arbeidspakke | Repo | Avhenger av |
|---|---|---|---|
| 6.0 | Avklare Å14–Å18 med fag, arkiv og sikkerhet. Oppdatere PVK og ROS. | – | – |
| 6.1 | Kontrakt: `VedleggReferanse`, `Dokumenttype` og feltet i `UtvidetOmstillingsstoenad`. Ny `common`-versjon og bump i pe. | felles, pe | Å14 |
| 6.2 | PDF-mal: seksjon «Dokumenter» i `utvidet_omstillingsstoenad_v1` | felles | 6.1 |
| 6.3 | Infrastruktur i dev: bucket, ClamAV-outbound, ressurser og eventuell secret | pe | Å16 |
| 6.4 | Vedleggsmodul i innsendt-soeknad: V13, filkontroll, ClamAV-klient, PDF-konvertering, lagring og endpoints | pe | 6.3 |
| 6.5 | Kobling til søknaden: validering og låsing i `POST /api/soeknad`, krav om `PROSESSERING`, sletting ved kladdsletting og utløp, oppryddingsjobb | pe | 6.4 |
| 6.6 | Journalføring: vedlegg i T2, brevkode og kategori som parametere, T4 markerer for sletting | pe | 6.5, Å15 |
| 6.7 | Node-server: strømmende proxy for opplasting, ingress-annotasjoner i UI-appen | pe | 6.4 |
| 6.8 | Steg 6 i UI: Aksel `FileUpload`, dokumenttype, feilmeldinger på nb/nn/en, kladd, `GET /api/vedlegg` ved oppstart, oppsummering og mapping | pe | 6.1, 6.7 |
| 6.9 | Observerbarhet: metrikker, alarmer og driftsrutine | pe | 6.5 |
| 6.10 | Ende-til-ende i dev, med EICAR-testfil, stor fil, kryptert PDF, utløpt kladd og stoppet mottak | alle | 6.6, 6.8, 5.16 |
| 6.11 | Prod: replikaer, prod-manifest og toggle | pe | 6.10, Å9 |

Spesifikasjonen for steg 6 og oppsummeringen oppdateres i `spesifikasjon.md` før 6.8 starter (B6).

## Toggle og rollback

Ny Unleash-toggle `pensjon-etterlatte.innsendt-soeknad.utvidet-oms-vedlegg`, standard av. Den virker bare når `utvidet-oms-mottak-prosessering` også er på.

- UI viser opplasting bare når togglen er på. Ellers vises dagens tomme steg.
- Backend avviser opplasting når togglen er av. En søknad med vedlegg avvises hvis mottaksflyten ikke blir `PROSESSERING`. Vi forkaster aldri vedlegg uten å si fra.
- Rollback: Slå av togglen. Vedlegg på kladder slettes når kladden utløper. Innsendte søknader fortsetter gjennom kjeden og journalføres med vedleggene.

## Observerbarhet

- `vedlegg_opplasting_total{resultat}` med `ok`, `virus`, `filtype`, `for_stor`, `ugyldig` og `feil`
- `vedlegg_skanning_sekunder` (histogram)
- `vedlegg_skal_slettes` og alder på eldste rad som venter på sletting
- alder på eldste innsendte vedlegg som ikke er journalført

Alarmer:

- ClamAV feiler på mer enn 5 % av forsøkene i 10 minutter
- vedlegg har ventet på sletting i mer enn 24 timer
- innsendt vedlegg er ikke journalført etter 24 timer

## Tester

- Enhetstester for filkontroll: falsk PDF med feil endelse, kryptert PDF, PDF med JavaScript, PNG med GPS i EXIF (skal forsvinne) og for store filer.
- ClamAV-klient mot WireMock: `OK`, `FOUND`, 503 og timeout. Alt annet enn `OK` skal avvise fila.
- Integrasjonstester med Postgres i Testcontainers og `LocalStorageHelper` fra google-cloud-storage:
  - eierskap: annen brukers id gir 404
  - kladd fra en annen `kilde` gir 404
  - vedlegg som ikke er referert ved innsending, blir markert for sletting
  - innsending uten `PROSESSERING` avvises
  - T2 bygger journalpost med vedleggene
  - T4 markerer for sletting, og jobben sletter objekt og rad
- UI: vitest for mapping og validering, Cypress med axe for steg 6.
- Lokalt: utvid `runLokalt` med fake ClamAV og bucket i minnet.

## Åpne spørsmål

Legges inn i `beslutninger.md` som Å14–Å18.

- **Å14 Hvilke dokumenter og hvilke valg?** Hvilke dokumenttyper trengs for utdanning og tiltak? Er vedlegg påkrevd, eller kan bruker velge «sender senere» eller «har sendt før»? Hva skjer med ettersending?
- **Å15 Arkivering:** Hvilken brevkode og dokumentkategori skal søknaden og vedleggene ha? Godtar dokarkiv PDF i `ARKIV`-varianten, eller kreves PDF/A? Hvor stor kan én journalpost-request være?
- **Å16 Kryptering og myk sletting:** Skal vi kryptere i appen i tillegg til GCS? Hva er soft delete-policyen på Nais-buckets, og er den akseptabel?
- **Å17 Grenser:** Størrelse per fil, antall og total per søknad.
- **Å18 Stoppet mottak:** Hvor lenge kan innsendte vedlegg ligge hvis mottaket står stille? Henger sammen med Å10 og livssyklusregelen på 30 dager.
