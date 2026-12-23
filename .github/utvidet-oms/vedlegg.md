# Vedlegg i søknaden om utvidet omstillingsstønad

Teknisk vurdering og plan for Å4 og fase 6 i [veikartet](veikart.md). Planen er et forslag fra 2026-12-09 og er ikke besluttet. Når teamet har valgt løsning, flyttes valgene til [`beslutninger.md`](beslutninger.md) som B-punkter.

## Endret 2026-12-10: vedlegg før prosessering (B16)

Vedleggene skal i prod før vi tar i bruk prosessering. De går derfor gjennom dagens Kafka-løp, ikke gjennom task-kjeden i fase 5. Avsnittene under er oppdatert. Implementasjonsstatusen for 6.3–6.7 beskriver koden på den parkerte stabelen, og hva som kan gjenbrukes, står i [veikartet](veikart.md#hva-er-gjort-kartlagt-2026-12-10).

1. **Gjenny journalfører vedleggene.** `NySoeknadRiver` i etterlatte-behandling-kafka journalfører allerede søknaden. `JournalfoerSoeknadService` henter vedleggs-PDF-ene fra innsendt-soeknad med maskintoken (Azure) og legger dem i samme journalpost. Innsendt-soeknad trenger da ikke tilgang til dokarkiv (Å11).
2. **Søknaden bærer bare referanser.** `soeknad_innsendt` har `VedleggReferanse` i søknaden (6.1). Filene går aldri over Kafka.
3. **Sletting etter arkivering.** Når `@dokarkivRetur` kommer tilbake og `JournalpostSkrevet` setter `ARKIVERT`, blir vedleggene `SKAL_SLETTES` i samme transaksjon. `VedleggOppryddingJobb` sletter dem.
4. **Ingen mottaksflyt og ingen motor.** B14 er erstattet. Kravet om `PROSESSERING`, `VEDLEGG_MOTTAK_AV` og kravet om at søknadsmottaket er aktivert, fjernes. Vedleggsmodulen styres bare av `VEDLEGG_BUCKET` og Unleash-togglen.
5. **Egen migrering.** Vedleggstabellen kommer som `V10__vedlegg.sql` uten V10–V12 fra fase 5. Dev-databasen har kjørt V10–V13 fra stabelen og må ryddes først. Se [Rydde dev-databasen](#rydde-dev-databasen).
6. **Gjenny og retry.** Feiler hentingen, gjør `NySoeknadRiver` som når dokarkiv ikke svarer: den gir opp meldingen, og innsendt-soeknad publiserer søknaden på nytt etter 45 minutter (`SELECT_OLD`). `eksternReferanseId` hindrer dobbel journalpost.

## Endret etter gjennomgang 2026-12-09

Punkt 1, 2 og 5 under er erstattet av B16 (se over). Der det står T2, gjelder det nå `JournalfoerSoeknadService` i Gjenny.

Planen ble gjennomgått mot koden på `utvidet-oms-mottak-prosessering` før 6.3 og 6.4 startet. Endringene er innarbeidet i avsnittene under.

1. **Av i prod uten konfigurasjon.** En merge i pe deployer til prod. Vedleggsmodulen starter bare når `VEDLEGG_BUCKET` er satt og søknadsmottaket med prosessering er aktivert. Unleash alene er ikke nok.
2. **Bygger på fase 5.** Unleash og V10–V12 i innsendt-soeknad finnes bare på `utvidet-oms-mottak-prosessering`. Fase 6 bygger videre på den branchen.
3. **Vedlegg hører til kladden.** For utvidet OMS er kladden og søknaden samme rad. BP lager én søknad per barn av kladden (`slettOgKonverterKladd`). Der må vedleggene flyttes til riktig søknad ved innsending. Det løses når BP tar i bruk vedlegg.
4. **Grense for bildestørrelse.** Et lite PNG- eller JPEG-bilde kan bli flere hundre MB når det dekodes. Bredde og høyde leses fra headeren, og bildet avvises før dekoding hvis det er for stort.
5. **Søknad med vedlegg går alltid til prosessering.** Når motoren er aktivert, får en søknad med vedlegg mottaksflyt `PROSESSERING` uavhengig av mottakstogglen. Den avvises bare hvis motoren er av. Bruker skal ikke bli stående fast på siste steg.
6. **Tabellen er fasit.** Alle `LAGRET`-vedlegg på kladden blir med ved innsending. Referansene i søknaden kontrolleres mot tabellen. 6.5 venter derfor ikke på kontrakten (6.1).
7. **Opplasting teller som aktivitet.** `SLETT_UTGAATTE_KLADDER` ser bare på `hendelse`. Spørringen må også se på `vedlegg.opprettet`. Sletting av kladd og markering av vedlegg må skje på samme connection, som ferdigstillingen i 5.7.
8. **Grenser under samtidighet og misbruk.** Antall og total kontrolleres med `FOR UPDATE` på søknadsraden. Et tak på antall opplastinger per kladd, også slettede, hindrer at noen laster opp og sletter i løkke. Semaforen venter en kort stund og svarer så 503.
9. **PDF-mal uten filnavn.** Filnavn er ikke med i kontrakten og kan inneholde personopplysninger. PDF-en viser dokumenttype, som titlene i journalposten.
10. **Bucket.** Nais har ikke felt for myk sletting, så GCS-standarden på 7 dager gjelder (Å16). Nais støtter `daysSinceCustomTime`, som kan løse Å18.
11. **Mindre ting.** `sha256` brukes til å kontrollere fila når T2 leser den. ClamAV-klienten testes med Ktors `MockEngine`, som repoet bruker fra før. 6.3 er ikke blokkert av Å16.
12. **Ikke google-cloud-storage.** Biblioteket drar inn opentelemetry-sdk, opencensus, grpc og mer, og `checkLicense` feilet på 30 moduler. Appen bruker GCS JSON-API-et med en liten Ktor-klient og token fra metadataserveren (workload identity). Utvikleren valgte dette 2026-12-09.

### Midlertidige valg for 6.3 og 6.4

Valgene er samlet i `VedleggGrenser` og `Dokumenttype` i innsendt-soeknad, så de er lette å endre.

| Spørsmål | Valg nå |
|---|---|
| Å14 | Lokal enum `Dokumenttype` med `UTDANNING`, `ARBEIDSRETTET_TILTAK` og `ANNET`, ikke i kontrakten ennå. Vedlegg er valgfritt. |
| Å15 | Brukes ikke i 6.3 og 6.4. |
| Å16 | Ingen kryptering i appen. `noekkel_id` er tom. Lagringen ligger bak `VedleggLager`, så kryptering kan legges til uten å endre resten. Objektene lever kort, så vi trenger ingen migrering. |
| Å17 | 10 MB per fil, 10 filer og 30 MB totalt per søknad, 50 sider, 40 megapiksler per bilde, 30 opplastinger per kladd, 2 samtidige filer per pod og ClamAV-timeout på 95 sekunder |
| Å18 | `lifecycleCondition.age: 30` som i planen. `daysSinceCustomTime` vurderes i 6.6. |

### Implementasjonsstatus 6.3 og 6.4, PR F (2026-12-10)

F1 og F2 er merget til `main` 2026-12-23. F3 er i review, og F4 er en draft-PR (Nav-32647). Ingenting er deployet fra F4.

**Oppdelt 2026-12-15:** PR F er delt i fire PR-er fra `main` (`e6a9ffce`), så hver blir lettere å lese gjennom. F4 merger `main` når F1–F3 er merget.

| PR | Branch | Innhold | Tester lokalt |
|----|--------|---------|---------------|
| F1 | `forlenget-oms-vedlegg-bucket` | Tom bucket i `dev.yaml`. Appen bruker den ikke. ✅ [#2658](https://github.com/navikt/pensjon-etterlatte/pull/2658), merget 2026-12-23. | Bare YAML, ikke bygget |
| F2 | `forlenget-oms-vedlegg-clamav` | `ClamAvKlient` med tester og outbound til `clamav.nais-system`. Ingen kode kaller klienten. ✅ [#2659](https://github.com/navikt/pensjon-etterlatte/pull/2659), merget 2026-12-23. | 125 før review (2026-12-15) |
| F3 | `forlenget-oms-vedlegg-filkontroll` | `Filkontroll.kt` (`VedleggConfig`, `Avvisning`, `VedleggAvvist`), `PdfKonverterer`, `VedleggLager` og PDFBox. Ingen kode kaller dette. 🚧 I review. | 133 før review (2026-12-15) |
| F4 | `forlenget-oms-vedlegg-modul` | Resten: tabell, `VedleggDao`, `VedleggService`, endpoints, Unleash, `SoeknadDao`, `Application`, `dev.yaml` og lokal kjøring. Draft-PR. | 147 før review av F2 og F3 (2026-12-15) |

Filene i F2 og F3 var like som i F4 da PR-ene ble laget. Det stemmer ikke lenger, fordi begge er endret i review:

- **F2 (merget):** `Virusskanner` er fjernet. `Skanneresultat` heter `scanResultat`, `Ren` heter `CleanFil`, `skann` heter `scanFil`, og `tolk` heter `interpret`.
- **F3 (i review):** `VedleggGrenser` heter `VedleggConfig`, `skanneTimeout` heter `scanneTimeout`, og `Avvisning.FOR_MANGE` heter `FOR_MANGE_FILER`. `GcsVedleggLager` og `MetadataserverToken` har faste URL-er og ingen URL-parametere. Nettverksfeil og ugyldige tokensvar blir `VedleggLagerFeil` uten årsak.

**F4 må tilpasses når F3 er merget:** merge `main`, behold versjonen fra `main` av filene fra F2 og F3, og bruk de nye navnene i `VedleggKonfig`, `VedleggRoute`, `VedleggService` og `VedleggIntegrationTest`. Uten `Virusskanner` tar `VedleggService` `ClamAvKlient` direkte, og testen må fake ClamAV over HTTP (`MockEngine`) i stedet for lambdaen `skanning`. Filnavntesten ligger i `VedleggServiceTest`.

- **6.3:** `.nais/dev.yaml` har bucket `etterlatte-innsendt-soeknad-vedlegg-dev` (`publicAccessPrevention`, `cascadingDelete: false`, livssyklus 30 dager, ingen `retentionPeriodDays`), `VEDLEGG_BUCKET`, `CLAMAV_URL`, secret `my-application-unleash-api-token`, outbound til `clamav.nais-system` og `etterlatte-unleash-api.nav.cloud.nais.io`, og minne 512Mi/1Gi. Ingenting fra fase 5. Prod er ikke endret.
- **6.4:** Koden i `vedlegg/` er hentet uendret fra `e19e0a44`, bortsett fra `VedleggKonfig`. Migreringen heter `V10__vedlegg.sql` (V9 ligger i `db/gcp`). `VedleggKonfig.fraEnv` gir `null` uten `VEDLEGG_BUCKET`. Med bucket kreves `CLAMAV_URL` og Unleash-variablene. Togglen `pensjon-etterlatte.innsendt-soeknad.forlenget-oms-vedlegg` styrer bare opplastingen og er av som standard. `SoeknadDao` har fått `iTransaksjon` og `finnKladd(…, forOppdatering)`, og `apiModule` tar autentiseringen som parameter.
- **Ikke med:** kobling til søknaden (6.5, PR G), M2M-endepunkt og sletting etter `ARKIVERT` (PR H), `VedleggOppryddingJobb` og EXIF-orientering. Vedleggene blir derfor ikke med søknaden, og `DELETE /api/vedlegg` markerer bare `SKAL_SLETTES`. Ingenting slettes fra bucketen av appen. Det gjør livssyklusregelen etter 30 dager.
- **Lokalt:** `runLokalt` (`LokalVedlegg.kt`) har Postgres i Testcontainers, fake ClamAV som finner EICAR og kan feile med `/lokal/feil/clamav`, lager i minnet og usignerte innbyggertokens. Prøvd manuelt 2026-12-10 med PNG, EICAR forkledd som PDF, tekstfil, annen kilde, sletting, ClamAV nede og toggle av.
- **Tester:** innsendt-soeknad 145, 25 av dem for vedlegg (2026-12-10, før oppdelingen). `:apps:innsendt-soeknad:build` er grønn. `main` har ingen `ktlintCheck`- eller `checkLicense`-task, så ktlint ble kjørt med CLI-en på de endrede filene.

Stabelstatusen nedenfor er historikk. Listen «Gjenstår før 6.10» der gjelder fortsatt.

### Implementasjonsstatus 6.3 og 6.4 på stabelen (2026-12-09, historikk)

> Statusen under gjelder den parkerte stabelen, som bygger på prosessering. Den skal ikke merges som den er. Hva som kan gjenbrukes, står i [Arbeidspakker](#arbeidspakker-fase-6).

På pe `utvidet-oms-vedlegg-innsendt-soeknad`, som bygger på `utvidet-oms-mottak-prosessering`. Pushet og deployet til dev 2026-12-09. Bucketen finnes i GCP, men ingen opplasting er prøvd i dev.

- **6.3:** `.nais/dev.yaml` har bucket `etterlatte-innsendt-soeknad-vedlegg-dev` (`publicAccessPrevention`, `cascadingDelete: false`, livssyklus 30 dager, ingen `retentionPeriodDays`), outbound til `clamav.nais-system`, `VEDLEGG_BUCKET` og `CLAMAV_URL`, og minne 512Mi/1Gi. Prod er ikke endret.
- **6.4:** V13 `vedlegg`, `Filtype` fra innholdet, `ClamAvKlient` (v2, avviser alt annet enn OK), `PdfKonverterer` (PDFBox 3.0.8), `GcsVedleggLager` (JSON-API og metadataserveren), `VedleggDao`, `VedleggService` og `POST`/`GET`/`DELETE /api/vedlegg`. Togglen `pensjon-etterlatte.innsendt-soeknad.forlenget-oms-vedlegg` styrer bare opplastingen. Den het `…utvidet-oms-vedlegg` til 2026-12-09.
- **Lokalt:** `runLokalt` har fake ClamAV, som finner EICAR og kan feile med `/lokal/feil/clamav`, og en lager i minnet. Prøvd manuelt med PNG, EICAR forkledd som PDF, tekstfil, annen kilde, sletting og ClamAV nede.
- **Tester:** innsendt-soeknad 164 etter merge av `main` (25 nye for vedlegg). Bygg, `checkLicense` og ktlint på nye filer er grønne. CI henter efterlatte-prosessering med `READER_TOKEN`.

**Gjenstår før 6.10:**

- verifisere i dev at podden når `storage.googleapis.com` og metadataserveren, og at ClamAV svarer. Det gjøres gjennom node-serveren etter 6.7 (se [Prøving i dev](#prøving-i-dev-67)). Vi trenger ikke midlertidig inbound for `tokenx-token-generator`.
- opprette togglen i Unleash (dev)

### Implementasjonsstatus 6.5 og EXIF-orientering (2026-12-09)

På pe `utvidet-oms-vedlegg-kobling`, som bygger på `utvidet-oms-vedlegg-innsendt-soeknad`. Committet og pushet (`0384b09e`), uten PR og ikke deployet.

- **Innsending:** `PostgresSoeknadRepository.ferdigstillSoeknad(soeknad, velgMottak)` teller `LAGRET`-vedlegg etter `FOR UPDATE` på kladden og gir antallet til `velgMottak`. Alle `LAGRET`-vedlegg blir `INNSENDT` (`innsendt = now()`) i samme transaksjon som ferdigstillingen, flytvalget og T1. Repoet avviser `KAFKA` når søknaden har vedlegg, så tabellen alltid er fasit.
- **Flytvalg (B14):** `SoeknadService` gir søknader med vedlegg `PROSESSERING` når motoren er aktivert, uavhengig av mottakstogglen. Uten motor (`KunKafkaMottak`) svarer `POST /api/soeknad` 422 med `kode` `VEDLEGG_MOTTAK_AV`. Andre søknadstyper, flere søknader i samme innsending og innsending der innsender ikke er søker, gir 422 med `VEDLEGG_IKKE_STOETTET`. Siste regel dekker BP, der kladden ellers ville blitt konvertert og vedleggene slettet. Kontrollen kjøres før noe lagres, og på nytt under låsen. Kladden og vedleggene står da urørt.
- **Referanser:** Kontrakten har ikke vedleggsfeltet ennå (6.1). Når det kommer, kontrolleres referansene mot tabellen under samme lås.
- **Fjerning:** `DELETE /api/vedlegg/{id}` tar samme lås og svarer 409 når søknaden er sendt inn, så et vedlegg kan ikke forsvinne midt i innsendingen.
- **Sletting av kladd:** `DELETE /api/kladd`, `slettOgKonverterKladd` og `SLETT_UTGAATTE_KLADDER` markerer `LAGRET`-vedlegg `SKAL_SLETTES` på samme connection som slettingen. Hendelsen (`SLETTET`, `KONVERTERT` eller `UTGAATT`) skrives nå i samme transaksjon. `vedlegg.opprettet` regnes som aktivitet i utløpsspørringen.
- **`VedleggOppryddingJobb`:** Kjører på leader hvert femte minutt med `LeaderElection` og `fixedRateTimer`, som de andre jobbene. Den markerer først foreldreløse `LAGRET`-vedlegg (kladden ble slettet mens en opplasting pågikk) og sletter så opptil 100 vedlegg med `SKAL_SLETTES`: objektet først, deretter raden. Feil på ett vedlegg stopper ikke de andre. Metrikker: `etterlatte_vedlegg_skal_slettes` og `etterlatte_vedlegg_skal_slettes_eldste_sekunder`. `INNSENDT` røres aldri. T4 markerer i 6.6.
- **EXIF-orientering:** `ExifOrientering` leser bare orienteringen (tag 0x0112) fra APP1 i JPEG, i begge byterekkefølger, og uten nye avhengigheter. Ugyldig eller manglende EXIF gir normal orientering. Bildet roteres eller speiles i hele 90 grader etter dekoding, og subsamplingen tar hensyn til at bredde og høyde bytter plass. PDF-en lages fortsatt fra pikslene, så ingen EXIF følger med. PNG med `eXIf` roteres ikke. Det er uvanlig fra mobil.
- **Lokalt:** `POST /lokal/vedlegg/opprydding` kjører jobben én gang. Prøvd med `runLokalt`. Opplasting og innsending med mottakstogglen av ga `PROSESSERING` og T1. Etter det ga både ny opplasting og `GET /api/vedlegg` 409. Sletting av kladd fulgt av opprydding slettet objekt og rad.
- **Tester:** innsendt-soeknad har 175 tester, 11 av dem nye: innsending låser vedlegg og tvinger prosessering, avvisning uten motor, avvisning av andre typer og konvertering, innsending som venter på opplastingens lås, opplasting som blir ferdig etter innsendingen, sletting og konvertering av kladd, foreldreløse vedlegg, jobben (objekt borte og GCS-feil), utløp med nylig opplasting og EXIF-orientering 6 og 1–8. Bygg, `checkLicense` og ktlint på endrede linjer er grønne. En mutasjonssjekk viser at EXIF-testen feiler uten rotasjon.

### Implementasjonsstatus 6.7 (2026-12-09)

På pe `utvidet-oms-vedlegg-node-server`, som bygger på `utvidet-oms-vedlegg-kobling`. Pushet (`c0fa07af`), uten PR. UI-appen er deployet til dev 2026-12-09, og innloggingen virker. innsendt-soeknad i dev kjører fortsatt `3056d16f` (6.3 og 6.4), så opplasting er ikke prøvd.

- **Handler:** `src/routers/vedleggOpplasting.ts` i etterlatte-node-server er registrert på `POST {basePath}/api/api/vedlegg` før `parser.json()` og den generelle proxyen. Den svarer 401 uten token, 411 uten `content-length`, 413 med `{ kode: "FOR_STOR" }` over `MAKS_OPPLASTING_BYTES` (10 MiB + 64 KiB, som `MULTIPART_MARGIN` i innsendt-soeknad) og 415 når det ikke er `multipart/form-data`. Deretter valideres ID-porten-tokenet (401 ved feil), og vi bytter til TokenX (502 ved feil).
- **Strømming:** Requesten går uendret til `POST /api/vedlegg` med `authorization`, `content-type`, `content-length`, `accept` og `x_correlation_id`. Andre headere, også cookies, blir ikke sendt videre. `kilde` settes fra `NAIS_APP_NAME`, og bare `dokumenttype` hentes fra spørringen. Status, `content-type` og innholdet i svaret, også `{ kode }`, sendes uendret tilbake. Timeouten er 110 sekunder (504), mellom ClamAV-timeouten (95 s) og ingress-timeouten (120 s). Når klienten forsvinner, avbrytes kallet til innsendt-soeknad.
- **To feller som er løst:** Bodyen går gjennom en `PassThrough`, så en feil mot innsendt-soeknad ikke river ned forbindelsen til klienten. Svarer innsendt-soeknad før hele fila er lest, leser og kaster vi resten. Ellers blir keep-alive-forbindelsen fra Wonderwall hengende i 5 sekunder. innsendt-soeknad leser hele fila før den svarer 404 eller 409, så bare 400, 401, 413 og 415 kan komme tidlig. Node-serveren fanger de fleste av dem selv.
- **Logging:** Bare status, tid og byte. Aldri fnr, filnavn, filinnhold eller feilmeldinger fra token-validering. Testene kontrollerer dette.
- **Proxy:** `GET /api/vedlegg`, `DELETE /api/vedlegg/{id}` og 422 fra `POST /api/soeknad` går gjennom `proxy.ts` som før. 201 og 204 logges ikke lenger som feil. Token-tjenestene kan byttes ut i tester (`auth/tokentjenester.ts`).
- **Mock:** `yarn start:utvidet-oms` har vedlegg i minnet: POST med ett sekunds forsinkelse, GET og DELETE. Filnavn med «virus» gir `VIRUS`, med «kryptert» gir det `KRYPTERT_PDF`, og over 10 filer gir `FOR_MANGE`. Sletting av kladden tømmer vedleggene. Resten av 2.2 (person, `har_sak` og kladd) fantes fra før.
- **Ingress:** Nais byttet fra nginx til HAProxy i mai 2026 (nais/doc `1d70aea7`). Bare `haproxy.org/`-annotasjoner kopieres, så `nginx.ingress.kubernetes.io/proxy-body-size` har ingen effekt. UI-appen har fått `haproxy.org/timeout-server: "120s"` i `dev.yaml` (standard er 60 s). Nais dokumenterer ingen grense for body-størrelse. Wonderwall har heller ingen grense, og ingen lese- eller skrivetimeout (`nais/wonderwall` `60b9957`, `pkg/server/server.go`). Begge deler må bekreftes med en fil på nær 10 MB i dev.
- **Nettverk:** `metadata.google.internal:80` og `private.googleapis.com:443` er åpne som standard i Nais. innsendt-soeknad trenger derfor ingen `external`-regel for GCS. Det må bekreftes i dev.
- **Tester:** Node-serveren har fått sitt første testoppsett: `node:test` med ts-node, som allerede fulgte med ts-node-dev. `yarn test` kjører `tsc` og deretter `src/**/*.test.ts`, og CI kjører `yarn test` fra før. 23 tester: strømming uendret på og under grensen, bare nødvendige headere, videreformidling av 201, 400, 404, 409, 413, 422 og 503, 401, 411, 413, 415, 502 og 504, klient som forsvinner, tidlig svar fra innsendt-soeknad med keep-alive, logger uten fnr og filnavn, og GET og DELETE gjennom proxyen. En mutasjonssjekk viser at keep-alive-testen feiler uten uttømmingen. Bygg er grønt. Biome har ingen feil i nye filer.
- **Felles node-server:** Endringen bygger og deployer alle UI-appene ved merge til `main`, også BP, OMS og selvbetjening i prod. Handleren er ufarlig der: innsendt-soeknad i prod har ingen vedleggsrute (404), og selvbetjening-backend har heller ingen.

### Prøving i dev (6.7)

> Oppskriften ble laget for stabelen. Opplastingen (test 1–10) gjelder fortsatt. Test 11 forutsetter prosessering og gjelder ikke etter B16. Etter 6.13 skal stabelen ikke deployes til dev igjen.

**Rekkefølge** (spør før deployment og Unleash):

1. Deploy innsendt-soeknad (utvikleren kjører den, fordi agentens sandkasse ikke tillater `gh workflow run`): `gh workflow run app-innsendt-soeknad.yaml --ref utvidet-oms-vedlegg-node-server -f deploy-prod=false`. Branchen inneholder 6.5, som ikke er deployet ennå. Koden for innsendt-soeknad er lik den på `utvidet-oms-vedlegg-kobling`.
2. ✅ UI-appen er deployet fra `utvidet-oms-vedlegg-node-server` (`c0fa07af`, 2026-12-09).
3. Prøv opplasting med togglen av. Forventet: 404 fra innsendt-soeknad. Det bekrefter ingress, Wonderwall, node-serveren, TokenX og ruten uten å røre GCS eller ClamAV.
4. ✅ Togglen `pensjon-etterlatte.innsendt-soeknad.forlenget-oms-vedlegg` er opprettet i Unleash og slått på for development (utvikleren, 2026-12-09). innsendt-soeknad bruker navnet fra og med commiten etter `e56b6a19`. Deploy den før du prøver.

**Oppsett:** Logg inn med en testbruker fra TestID på `https://etterlatte.ansatt.dev.nav.no/utvidet-omstillingsstonad/soknad` (naisdevice). Bruk en testbruker som har OMS-sak i dev. Start søknaden og gå til steg 2, så kladden blir lagret.

**I nettleseren (enklest):** Lim inn dette i DevTools-konsollen på søknadssiden. Nettleseren sender session-cookien selv. Det dukker opp en filvelger med rød ramme øverst til venstre. Velg én eller flere filer, så lastes de opp, og svaret havner i konsollen.

```js
const api = '/utvidet-omstillingsstonad/soknad/api/api/vedlegg'
const vis = async (r) => console.log(r.status, await r.text())
let dokumenttype = 'UTDANNING' // eller 'ARBEIDSRETTET_TILTAK' / 'ANNET'
const velger = Object.assign(document.createElement('input'), { type: 'file', multiple: true })
velger.style = 'position:fixed;top:8px;left:8px;z-index:99999;background:#fff;padding:8px;border:2px solid red'
velger.onchange = async () => {
    for (const fil of velger.files) {
        const data = new FormData()
        data.append('file', fil)
        const start = performance.now()
        const r = await fetch(`${api}?dokumenttype=${dokumenttype}`, { method: 'POST', body: data })
        console.log(fil.name, `${Math.round(performance.now() - start)} ms`)
        await vis(r)
    }
    velger.value = ''
}
document.body.append(velger)
const liste = () => fetch(api).then(vis)
const slett = (id) => fetch(`${api}/${id}`, { method: 'DELETE' }).then(vis)
```

Bruk så `liste()` og `slett('<id>')` i konsollen. `dokumenttype = 'ANNET'` bytter type for neste opplasting.

**I Terminal (curl):** Kopier verdien av cookien `io.nais.wonderwall.session` fra Application → Cookies i DevTools. Kommandoene under er bash og skal kjøres i Terminal, ikke i konsollen.

```bash
export SOKNAD=https://etterlatte.ansatt.dev.nav.no/utvidet-omstillingsstonad/soknad
export COOKIE='io.nais.wonderwall.session=<verdi>'
last_opp() { curl -sS -w '\n%{http_code} %{time_total}s\n' -b "$COOKIE" -F "file=@$1" "$SOKNAD/api/api/vedlegg?dokumenttype=${2:-UTDANNING}"; }
```

**Testfiler** (lag dem i en tom mappe, uten personopplysninger):

```bash
echo Testdokument > test.txt && cupsfilter test.txt > test.pdf 2>/dev/null
python3 - <<'EOF'
import os, struct, zlib
def png(navn, b, h, rad):
    c = lambda t, d: struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))
    data = b''.join(b'\0' + rad(y) for y in range(h))
    open(navn, 'wb').write(b'\x89PNG\r\n\x1a\n' + c(b'IHDR', struct.pack('>IIBBBBB', b, h, 8, 2, 0, 0, 0)) + c(b'IDAT', zlib.compress(data)) + c(b'IEND', b''))
png('test.png', 800, 600, lambda y: bytes([200, 220, 255]) * 800)
png('stor.png', 1700, 1700, lambda y: os.urandom(1700 * 3))  # cirka 8,7 MB som ikke lar seg komprimere
eicar = rb'X5O!P%@AP[4\PZX54(P^)7CC)7}$EICAR-STANDARD-ANTIVIRUS-TEST-FILE!$H+H*'
open('eicar.pdf', 'wb').write(b'%PDF-1.4\n1 0 obj\n<< /Type /EmbeddedFile /Length ' + str(len(eicar)).encode() + b' >>\nstream\n' + eicar + b'\nendstream\nendobj\ntrailer\n<< >>\n%%EOF\n')
EOF
head -c 11000000 /dev/urandom > for-stor.pdf
```

Virusprogrammet på Mac-en kan sette `eicar.pdf` i karantene. Lag den rett før bruk, og slett den etterpå.

| # | Test | Kommando | Forventet |
|---|------|----------|-----------|
| 1 | Togglen av | `last_opp test.pdf` | 404 |
| 2 | PDF | `last_opp test.pdf` | 201 med `id`, `antallSider: 1` |
| 3 | PNG | `last_opp test.png ARBEIDSRETTET_TILTAK` | 201 |
| 4 | Mobilbilde på høykant | Ta et bilde av et ark med «TOPP» skrevet øverst. Bruk JPEG (iPhone: Kamera → Formater → Mest kompatibel). `last_opp bilde.jpg ANNET` | 201. Hent PDF-en med `gcloud storage cp gs://etterlatte-innsendt-soeknad-vedlegg-dev/vedlegg/<id> .`, og kontroller at teksten står riktig vei. |
| 5 | HEIC | `last_opp bilde.heic` | 400 `FILTYPE` |
| 6 | EICAR | `last_opp eicar.pdf` | 400 `VIRUS`. Gir den 400 `UGYLDIG_FIL` eller 201, pakker ikke ClamAV ut PDF-strømmer. Da må det avklares med Nais. |
| 7 | Stor, men gyldig | `last_opp stor.png` | Svar fra innsendt-soeknad (201, eller 400 `FOR_STOR` hvis PDF-en blir over 10 MB), ikke 413 eller 504 fra ingressen. Se på `time_total`. |
| 8 | For stor | `last_opp for-stor.pdf` | 413 `{"kode":"FOR_STOR"}` fra node-serveren, uten kall til innsendt-soeknad |
| 9 | Liste | `curl -sS -b "$COOKIE" "$SOKNAD/api/api/vedlegg"` | Vedleggene fra 2–4 og 7 |
| 10 | Sletting | `curl -sS -o /dev/null -w '%{http_code}\n' -X DELETE -b "$COOKIE" "$SOKNAD/api/api/vedlegg/<id>"` to ganger | 204, så 404. Innen fem minutter: «Slettet 1 vedlegg fra bucket og tabell». |
| 11 | Innsending | Fullfør søknaden i nettleseren og send inn | 200 og kvittering. Søknaden får `PROSESSERING`, og vedleggene blir `INNSENDT`. Ny opplasting gir 409. T2 journalfører uten vedlegg til 6.6 er ferdig, og kan stoppe på dokarkiv (Å11). Innsendte vedlegg blir liggende til livssyklusregelen sletter dem etter 30 dager, fordi T4 ikke markerer dem før 6.6. |

**Sjekk i loggene** (Grafana Loki, `service_name` = `innsendt-soeknad` og `utvidet-omstillingsstoenad-ui`):

- **GCS og metadataserveren virker:** «Vedlegg <id> lagret på søknad <id> (filtype=…, stoerrelse=…, sider=…)». Lagringen krever både token fra metadataserveren og opplasting til `storage.googleapis.com`.
- **GCS eller metadataserveren feiler:** 500 og «Uventet feil i vedlegg-API (no.nav.etterlatte.vedlegg.VedleggLagerFeil)». Loggen skiller ikke mellom GCS og metadataserveren, siden bare klassenavnet logges. Andre klassenavn, som `java.net.ConnectException`, `UnresolvedAddressException` eller `HttpRequestTimeoutException`, peker på nettverket.
- **ClamAV virker:** 201 eller «Vedlegg avvist: VIRUS». Feiler skanningen: 503 og «Vedlegg kunne ikke kontrolleres: …».
- **Node-serveren:** «Opplasting av vedlegg: <status> etter <ms> ms (<byte> byte)». 413 uten en slik linje betyr at noe før node-serveren avviste fila.
- **Ingressen:** I Grafana Log Explorer velger du tjenesten `nais-ingress` og filtrerer på `ingress_name`. Der ser du status og tid for requester som stoppes i HAProxy.
- **Metrikk:** `etterlatte_vedlegg_opplasting_total{resultat}`.

## Anbefaling

Bruker laster opp vedlegg i steg 6. `innsendt-soeknad` tar imot fila, kontrollerer og virusskanner den med ClamAV, gjør den om til PDF og lagrer den i en egen GCS-bucket. Vedlegget knyttes til kladden (samme `soeknad.id`) fra første opplasting. Ved innsending låses vedleggene til søknaden, og søknaden går til Kafka som i dag. `NySoeknadRiver` i Gjenny henter vedleggene fra innsendt-soeknad og legger dem i samme journalpost som søknaden. Når journalposten er bekreftet (`ARKIVERT`), sletter innsendt-soeknad filene (B16).

- Vi lager egen lagring i innsendt-soeknad og bruker ikke `familie-dokument`. Begrunnelsen står under [Alternativer](#alternativer).
- Vedleggene går gjennom dagens Kafka-løp. Prosessering (fase 5) er ikke en forutsetning.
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

POST /api/soeknad (én transaksjon med FOR UPDATE på kladden, som i dag + vedlegg):
  alle LAGRET-vedlegg på kladden → INNSENDT (tabellen er fasit)
  referansene i søknaden må være de samme som vedleggene på kladden
  annen søknadstype med vedlegg → 422, ingenting lagres

SoeknadPubliserer → soeknad_innsendt på Kafka (søknaden med VedleggReferanse, ingen filer)
  └─ NySoeknadRiver (sb, etterlatte-behandling-kafka)
       └─ JournalfoerSoeknadService
            GET innsendt-soeknad /api/mottak/soeknad/{id}/vedlegg/{vedleggId} (Azure)
            søknads-PDF + ett dokument per vedlegg i samme journalpost
  ← soeknad_innsendt med @dokarkivRetur
JournalpostSkrevet: ARKIVERT + vedlegg → SKAL_SLETTES (samme transaksjon)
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
- EF lagrer filene to ganger (bucket og Postgres) og rydder aldri søknader som ikke er journalført. Vi lagrer én gang og sletter når søknaden er journalført.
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
- Ikke sett `retentionPeriodDays`. Den hindrer sletting før perioden er ute, og da kan vi ikke slette når søknaden er journalført.
- `lifecycleCondition.age: 30` er et sikkerhetsnett for objekter appen ikke har slettet. Regelen gjelder alle objekter, også innsendte vedlegg i et mottak som har stått stille i 30 dager. Derfor trengs alarmen i [Observerbarhet](#observerbarhet) (Å18).
- Objektnavnet er `vedlegg/{uuid}`. Det inneholder ikke fnr, søknads-id eller filnavn.

### Tabell (V10)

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

`id` er både vedleggs-id og objektnavn. Den heter `V10__vedlegg.sql` på `main`, fordi V9 ligger i `db/gcp` (B16). På stabelen het den V13. `cloudsqliamuser` får ikke lesetilgang, fordi filnavn kan inneholde personopplysninger. `V2` gir bare tilgang til tabellene som fantes da.

Rekkefølgen ved opplasting er objekt først, deretter rad. Feiler raden, blir objektet liggende uten rad til livssyklusregelen tar det. Det er bedre enn en rad som peker på et objekt som ikke finnes.

### Kryptering

GCS krypterer alt i hvile med Googles nøkler. Teammedlemmer med tilgang til GCP-prosjektet kan likevel lese objektene. Vi anbefaler derfor kryptering i appen:

- AES-256-GCM med tilfeldig 96-bits nonce per objekt, lagret foran chifferteksten
- nøkkel i en Nais-secret, med `noekkel_id` på raden så vi kan rotere
- ingen nøkkel avledet fra fnr

Endelig valg tas i ROS-en (Å16).

## Virusskanning og filkontroll

All kontroll skjer i innsendt-soeknad før noe lagres. Vi stoler ikke på filendelse eller `Content-Type` fra nettleseren.

1. Avvis med 413 hvis `Content-Length` er over grensen. Fildelen leses med en egen bytegrense, slik at grensen også gjelder når headeren mangler.
2. Finn filtype fra innholdet (magic bytes). Godta PDF, JPEG og PNG.
3. Skann med `PUT http://clamav.nais-system/api/v2/scan`. Bare `result: OK` godtas. `FOUND` gir 400 med koden `VIRUS`. `ERROR`, 503 og timeout gir 503, og bruker kan prøve igjen. Timeout på klienten bør være litt over ClamAVs frist på 90 sekunder.
4. Konverter med PDFBox:
   - Bilder dekodes, skaleres ned ved behov og legges på en PDF-side. Det fjerner EXIF-data som GPS-posisjon.
   - PDF-er må kunne åpnes og ikke være krypterte eller passordbeskyttet. Vi fjerner JavaScript, innebygde filer og XFA-skjema.
   - Grense på antall sider.
5. Lagre resultatet (PDF) og regn ut `sha256` av det vi lagrer.

Konverteringen skjer ved opplasting, så bruker får beskjed med en gang hvis fila ikke kan brukes. Vi lagrer bare PDF-en, ikke originalen.

Bildets bredde og høyde leses fra headeren før dekoding. Bilder over 40 megapiksler avvises, og store bilder dekodes med subsampling ned mot A4 i 300 dpi. Det holder minnebruken nede.

En semafor begrenser hvor mange filer én pod behandler samtidig (2). Er det ikke plass innen 10 sekunder, svarer appen 503.

Unntak fra PDFBox og ImageIO kan inneholde biter av fila. De blir aldri logget eller sendt videre, bare en avvisningskode.

JPEG roteres etter EXIF-orienteringen før bildet legges på siden, så mobilbilder tatt på høykant står riktig vei. Bare orienteringen leses. PNG med `eXIf` roteres ikke.

### Grenser (midlertidige, Å17)

| Grense | Forslag | Hvorfor |
|---|---|---|
| Per fil | 10 MB | Som EF. Dekker telefonbilder og skannede dokumenter. |
| Antall per søknad | 10 | Hindrer misbruk. Utvidet OMS trenger sjelden mer enn 1–3. |
| Totalt per søknad | 30 MB | Journalposten sendes som én JSON-request med base64 (cirka 40 MB). Må stemme med grensen i dokarkiv (Å15). |
| Sider per PDF | 50 | Begrenser CPU og minne i PDFBox. |
| Piksler per bilde | 40 millioner | Hindrer at et lite bilde med enorme dimensjoner fyller minnet |
| Opplastinger per kladd | 30, også slettede | Hindrer at noen laster opp og sletter i løkke |
| Samtidige filer per pod | 2 | Begrenser minne og CPU |

## Auth og eierskap

- Samme auth som kladden: ID-porten i UI, TokenX fra node-serveren, `pid` gir fnr i innsendt-soeknad.
- Alle vedleggs-endpoints slår opp kladden på fnr og `kilde`, akkurat som `GET /api/kladd`. Vedlegget må høre til den kladden. Ellers svarer vi 404, ikke 403, så ingen kan prøve seg fram til andres vedleggs-id-er.
- Opplasting krever en kladd med status `LAGRETKLADD`. UI lagrer kladden ved stegbytte, så den finnes når bruker kommer til steg 6.
- `POST /api/soeknad` tar med alle `LAGRET`-vedlegg på kladden. Når kontrakten får referanser (6.1), må de stemme med tabellen.
- Antall og total kontrolleres på nytt med `FOR UPDATE` på søknadsraden når raden lagres. Det er samme lås som ferdigstillingen bruker.
- Første versjon har ikke endpoint for å laste ned fila. Oppsummeringen viser bare filnavn. Det gir en mindre angrepsflate.

### Endpoints i innsendt-soeknad

| Endpoint | Svar |
|---|---|
| `POST /api/vedlegg?kilde=…&dokumenttype=…` (multipart, felt `file`) | 201 `{ id, filnavn, dokumenttype, stoerrelse, antallSider }`. 400 med `kode` `FILTYPE`, `FOR_STOR`, `FOR_MANGE`, `FOR_MANGE_SIDER`, `KRYPTERT_PDF`, `UGYLDIG_FIL` eller `VIRUS`. 413 når fila er over grensen. 404 uten kladd eller når togglen er av. 409 når søknaden er sendt inn. 503 når skanningen feiler eller appen er opptatt. |
| `GET /api/vedlegg?kilde=…` | Metadata for vedleggene på kladden. UI bruker dette når kladden lastes, fordi vedlegg kan være slettet siden sist. |
| `DELETE /api/vedlegg/{id}?kilde=…` | 204. Raden får `SKAL_SLETTES` og forsvinner fra lista med en gang. 409 når søknaden er sendt inn. |
| `POST /api/soeknad?kilde=…` | Som før. 422 med `kode` `VEDLEGG_IKKE_STOETTET` for andre søknadstyper med vedlegg eller når innsender ikke er søker. `VEDLEGG_MOTTAK_AV` fra stabelen utgår (B16). |
| `GET /api/mottak/soeknad/{soeknadId}/vedlegg/{vedleggId}` (Azure, bare `etterlatte-behandling-kafka`) | Ny (6.6). 200 med PDF-en når vedlegget hører til søknaden og er `INNSENDT`. 404 ellers. Kontrollerer `sha256` før svaret sendes. Ingen bruker-token. Navnet på stien er et forslag. |

## Node-server og ingress

Dagens proxy sender bare JSON (`JSON.stringify(req.body)`) og leser svaret som tekst. `parser.json()` har standardgrensen 100 kB. Opplasting har derfor en egen handler (`vedleggOpplasting.ts`, 6.7):

- registrert på `POST {basePath}/api/api/vedlegg` før `parser.json()` og den generelle proxyen
- avviser med 413 (`{ kode: "FOR_STOR" }`) når `content-length` er over grensen, 411 uten `content-length` og 415 når det ikke er `multipart/form-data`
- validerer ID-porten-token og bytter til TokenX som i `proxy.ts`
- strømmer requesten videre uendret med `content-type` og `content-length` (`node-fetch` med en `PassThrough` som body)
- sender bare med headerne som trengs, ikke `...req.headers`

`GET` og `DELETE` går gjennom dagens proxy.

Nais bruker HAProxy som ingress siden mai 2026, og bare `haproxy.org/`-annotasjoner har effekt. EF-oppskriften med `nginx.ingress.kubernetes.io/proxy-body-size` gjelder ikke lenger. UI-appen trenger lengre timeout mot backend, fordi skanningen kan ta opptil 95 sekunder:

```yaml
metadata:
  annotations:
    haproxy.org/timeout-server: "120s"
```

Nais dokumenterer ingen grense for body-størrelse i HAProxy, og Wonderwall har ingen. Node-serveren håndhever grensen. Bekreft i dev med en fil på nær 10 MB.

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

Filnavn og størrelse er ikke med i kontrakten. Innsendt-soeknad henter dem fra tabellen og stoler ikke på det klienten sender. PDF-malen `utvidet_omstillingsstoenad_v1` i ey-pdfgenrs får en seksjon «Dokumenter» som lister dokumenttypene, ikke filnavn. Den må tåle at lista er tom.

Tabellen er fasit. Alle `LAGRET`-vedlegg på kladden blir med ved innsending, og referansene i søknaden kontrolleres mot dem.

## Journalføring

Etter B16 journalfører Gjenny, som i dag. `JournalfoerSoeknadService` i etterlatte-behandling-kafka (sb) bygger i dag én `JournalpostDokument` med `ArkivPDF` og `OriginalJson`, og setter `eksternReferanseId` per søknad. Med vedlegg blir det slik:

- `dokumenter[0]` er søknaden, som i dag.
- `dokumenter[1..n]` er ett vedlegg hver, i rekkefølgen i `vedlegg` i søknaden. Hvert har én variant (`ARKIV`, filtype PDF) og tittel fra dokumenttypen, for eksempel «Dokumentasjon av utdanning». Filnavnet brukes ikke som tittel, siden det kan inneholde personopplysninger.
- Brevkode og dokumentkategori for vedleggene avklares med arkiv og fag (Å15).
- Gjenny henter hver fil fra innsendt-soeknad med maskintoken. behandling-kafka trenger outbound til innsendt-soeknad og Azure-scope for den. innsendt-soeknad trenger inbound fra `etterlatte-behandling-kafka`.
- Feiler hentingen, journalføres ingenting. `NySoeknadRiver` gir opp meldingen som ved feil fra dokarkiv, og innsendt-soeknad publiserer på nytt etter 45 minutter. `409` med `eksternReferanseId` hindrer dobbel journalpost hvis dokarkiv svarte, men svaret gikk tapt.
- Både `opprettJournalpost` og `opprettJournalpostForUkjent` tar med vedleggene.

Søknader uten vedlegg journalføres som før. En eldre versjon av behandling-kafka som ikke kjenner feltet, journalfører bare søknaden. Derfor må sb være deployet før togglen for vedlegg slås på i et miljø.

### Arkiv og visning i Gjenny

Joark er arkivet. Når Gjenny har journalført, ligger søknaden og vedleggene som egne dokumenter i én journalpost. Først når `@dokarkivRetur` er tilbake i innsendt-soeknad, markeres filene i bucketen for sletting (6.6).

Kontrollert i saksbehandling (`main`, 2026-12-10):

- **Dokumentoversikten på personen** viser vedlegg uten endringer. `Dokumentliste` og `DokumentRad` henter journalposter fra SAF (`dokumentoversiktBruker`) og viser «Vis» med et valg per dokument når journalposten har flere dokumenter. Saksbehandler ser tittelen vi setter, så tittelen må gi mening uten filnavn.
- **Oppgaven viser bare søknaden.** Utvidet OMS gir en `TILLEGGSINFORMASJON`-oppgave med journalpost-id som referanse (B4). `TilleggsinformasjonOppgaveModal` viser bare `dokumenter[0]`, altså søknaden. Saksbehandler ser ikke at det finnes vedlegg, med mindre hen går til dokumentoversikten. Dette rettes i 6.12.
- **PDF-en for søknaden** bør vise hvilke dokumenter som er lagt ved (6.2), så saksbehandler ser det i søknaden.
- **Ukjent bruker:** Journalposten har ikke bruker og vises ikke i dokumentoversikten før den er journalført manuelt. Vedleggene følger med i journalposten.
- **Behandlingsløpet (Å8):** Om vedleggene skal knyttes til en revurdering eller vises i behandlingen, avhenger av Å8. Inntil videre holder det at de finnes i journalposten og i oppgaven.

Ingenting av dette er prøvd i dev. Det krever at 6.6 er ferdig i både pe og sb.

## Sletting

Alle slettestier setter bare `status = 'SKAL_SLETTES'` og `skal_slettes = now()` i databasetransaksjonen. `VedleggOppryddingJobb` kjører på leader, sletter objektet i bucketen og deretter raden. Sletting i GCS kan gjentas uten skade, så jobben tåler å stoppe midt i.

| Hendelse | Hva skjer | Hvor |
|---|---|---|
| Bruker fjerner en fil | `SKAL_SLETTES` med en gang | `DELETE /api/vedlegg/{id}` |
| Bruker sletter kladden | alle vedlegg på søknaden `SKAL_SLETTES` | samme transaksjon som `DELETE /api/kladd` |
| Kladden konverteres (BP) | alle vedlegg `SKAL_SLETTES`. Innsendingen avviser dette når kladden har vedlegg, så det skjer bare ved samtidige kall. | samme transaksjon som `slettOgKonverterKladd` |
| Kladden utløper (72 timer uten aktivitet) | alle vedlegg `SKAL_SLETTES` | `SLETT_UTGAATTE_KLADDER`, samme transaksjon. Opplasting regnes som aktivitet (`vedlegg.opprettet`). |
| Kladden slettes mens en opplasting pågår | den nye raden blir `SKAL_SLETTES` | `VedleggOppryddingJobb` markerer `LAGRET`-vedlegg uten `innhold` |
| Søknaden sendes inn | alle `LAGRET` blir `INNSENDT`. Vedlegg bruker har fjernet, er allerede `SKAL_SLETTES`. | samme transaksjon som `POST /api/soeknad` |
| Søknaden er journalført | alle vedlegg `SKAL_SLETTES` | `JournalpostSkrevet`, samme transaksjon som `ARKIVERT` |
| Gjenny journalfører ikke | vedleggene blir liggende, og søknaden publiseres på nytt hvert 45. minutt | alarm og oppfølging som for søknader i dag (Å18) |
| Objekt uten rad | slettes etter 30 dager | livssyklusregel i bucketen |

Vi sletter aldri vedlegg fra en innsendt søknad før de er journalført. Søknaden er da mottatt av Nav, og vedleggene er en del av den.

GCS har myk sletting (soft delete) med 7 dagers oppbevaring som standard for nye buckets. Nais-spec har ikke felt for dette (kontrollert 2026-12-09), så standarden gjelder. Ta det med i ROS-en (Å16).

## Personvern og sikkerhet

- **PVK:** Behandlingen for innsendt-soeknad må oppdateres. Vi ber om studie- og tiltaksdokumentasjon, men bruker kan laste opp hva som helst, også helseopplysninger (artikkel 9). UI-teksten skal si hva vi trenger, og at bruker ikke skal sende mer.
- **ROS:** Ny risiko i TryggNok for opplasting (skadelig fil, tjenestenekt, feil eier, data som blir liggende). Tiltakene er i denne planen.
- **Lagringstid:** Fra opplasting til søknaden er journalført. Normalt er det minutter etter innsending, ellers maks 72 timer for kladder. Langtidslagringen er journalposten i Joark.
- **Logging:** Aldri fnr, filnavn eller filinnhold. Logg `vedleggId`, `soeknadId`, størrelse, filtype og resultat. Det gjelder også i behandling-kafka når den henter vedlegg.
- **Tilgang til filene:** Bare eieren (ID-porten-token) kan laste opp, se og slette på kladden. Bare `etterlatte-behandling-kafka` (Azure) kan hente innsendte filer, og bare for riktig søknad.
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
    inbound:
      rules:
        - application: etterlatte-behandling-kafka # 6.6, henting av vedlegg (Azure)
    outbound:
      rules:
        - application: clamav
          namespace: nais-system
```

etterlatte-behandling-kafka (sb) får tilsvarende `outbound` til `innsendt-soeknad`. Begge appene har Azure fra før. Det må kontrolleres i 6.6.

Prod kjører i dag med én replika og 320Mi minne. Synkron skanning på opptil 90 sekunder og PDF-konvertering tåler ikke det. Øk til minst 2 replikaer før vedlegg aktiveres i prod. Jobbene bruker leader election, så de tåler flere pods.

### Rydde dev-databasen

> **Utført 2026-12-10, engangsopprydding ([6.13 i veikartet](veikart.md#fase-6--vedlegg)).** Utvikleren deployet `main` til dev via GitHub Actions og ryddet deretter dev-databasen manuelt. SQL-en under er beholdt som historikk. Ikke kjør den på nytt før PR F, og ikke deploy stabelbranchene til dev igjen.

Dev-databasen til innsendt-soeknad har kjørt V10–V13 fra stabelen, og `SOEKNAD_MOTTAK_PROSESSERING` var `aktivert` i dev. En branch fra `main` med `V10__vedlegg.sql` feiler da i Flyway, fordi V10–V13 er kjørt med annet innhold og ikke finnes i koden. Rydd før vedleggsbranchen deployes, og ikke deploy stabelen til dev etterpå. Den legger tabellene inn igjen.

Sjekk først om det finnes søknader i prosesseringsløpet som ikke er ferdige. Etter ryddingen ser koden på `main` dem som Kafka-søknader og publiserer dem.

```sql
select mottaksflyt, count(*) from soeknad group by 1;
select version, description, checksum from flyway_schema_history where version::int >= 10 order by 1;
```

Ryddingen (krever en bruker med DDL-rettigheter i dev, ikke prøvd):

```sql
begin;
drop table if exists vedlegg;
drop table if exists soeknad_mottak;
drop trigger if exists soeknad_mottaksflyt_uendret on soeknad;
drop function if exists hindre_endret_mottaksflyt();
alter table soeknad drop column if exists mottaksflyt;
drop table if exists prosessering_task_hendelse;
drop table if exists prosessering_task;
delete from flyway_schema_history where version in ('10', '11', '12', '13');
commit;
```

Objekter i bucketen fra prøvingen blir slettet av livssyklusregelen etter 30 dager.

UI-appen får annotasjonene fra [Node-server og ingress](#node-server-og-ingress).

## Gjenbruk for BP og OMS

| Del | Generell? | Hva trengs for BP og OMS |
|---|---|---|
| Tabell, bucket, endpoints, skanning, sletting | Ja | Ingenting |
| Node-proxy | Ja, node-serveren er felles | `haproxy.org/timeout-server` i UI-appen |
| `VedleggReferanse` | Ja | Feltet i `Barnepensjon` og `Omstillingsstoenad`, og nye dokumenttyper |
| Journalføring | Ja, i `JournalfoerSoeknadService` | Ingenting ut over feltet i kontrakten. BP og OMS går gjennom `NySoeknadRiver` fra før. |
| UI-steg | Nei (B1) | Kopier komponenten, eller lag en felles pakke når andre søknad trenger den |

## Arbeidspakker (fase 6)

| # | Arbeidspakke | Repo | Avhenger av |
|---|---|---|---|
Revidert 2026-12-10 etter B16. Alt bygges fra `main` uten prosessering. Kode fra stabelen kan gjenbrukes der kolonnen «Fra stabelen» sier det.

| # | Arbeidspakke | Repo | Avhenger av | Fra stabelen |
|---|---|---|---|---|
| 6.0 | Avklare Å14–Å18 med fag, arkiv og sikkerhet. Oppdatere PVK og ROS. | – | – | – |
| 6.1 | Kontrakt: `VedleggReferanse`, `Dokumenttype` og feltet i `UtvidetOmstillingsstoenad`. Ny `common`-versjon og bump i pe og sb. | felles, pe, sb | Å14 | Nei, ikke startet |
| 6.2 | PDF-mal: seksjon «Dokumenter» i `utvidet_omstillingsstoenad_v1` | felles | 6.1 | Nei, ikke startet |
| 6.3 | Infrastruktur i dev: bucket, ClamAV-outbound, ressurser, inbound fra `etterlatte-behandling-kafka` | pe | – | Ja, `dev.yaml` uten `PROSESSERING`-variablene |
| 6.4 | Vedleggsmodul i innsendt-soeknad: `V10__vedlegg.sql`, filkontroll, ClamAV-klient, PDF-konvertering, lagring og endpoints. Starter når `VEDLEGG_BUCKET` er satt. | pe | 6.3, 6.13 | Ja, `e19e0a44`. `VedleggKonfig`, `ApplicationContext`, `LokalMottak` og README må skrives uten prosessering. |
| 6.5 | Kobling til søknaden: validering og låsing i `POST /api/soeknad`, sletting ved kladdsletting og utløp, oppryddingsjobb, EXIF-orientering | pe | 6.4 | Delvis, `0384b09e`. Fjern mottaksflyt, `velgMottak` og `VEDLEGG_MOTTAK_AV`. Låsing, sletting, jobben og EXIF kan gjenbrukes. |
| 6.6 | Journalføring i Gjenny: M2M-endepunkt i innsendt-soeknad, henting og journalføring i `JournalfoerSoeknadService` (også ukjent bruker), `outbound` i behandling-kafka, `SKAL_SLETTES` i `JournalpostSkrevet` (både `soeknadArkivert` og `soeknadTilDoffenArkivert`) | pe, sb | 6.1, 6.5, Å15 | Nei, ny |
| 6.7 | Node-server: strømmende proxy for opplasting, ingress-annotasjoner i UI-appen | pe | – | Ja, `c0fa07af`, uavhengig. Kan gå rett på `main`. |
| 6.8 | Steg 6 i UI: Aksel `FileUpload`, dokumenttype, feilmeldinger på nb/nn/en, kladd, `GET /api/vedlegg` ved oppstart, oppsummering og mapping | pe | 6.1, 6.7 | Nei, ikke startet |
| 6.9 | Observerbarhet: metrikker, alarmer og driftsrutine | pe | 6.5 | Delvis, metrikkene finnes i 6.4 og 6.5 |
| 6.10 | Ende-til-ende i dev, med EICAR-testfil, stor fil, kryptert PDF, utløpt kladd og stoppet journalføring. Vedleggene skal finnes i journalposten, i dokumentoversikten og i oppgaven i Gjenny, og være slettet fra bucketen. | alle | 6.6, 6.8, 6.12 | – |
| 6.11 | Prod: replikaer, prod-manifest og toggle | pe | 6.10 | – |
| 6.12 | Gjenny: `TilleggsinformasjonOppgaveModal` viser alle dokumentene i journalposten, ikke bare søknaden | sb | – (kan lages nå, nyttig også uten vedlegg) | Nei, ikke startet |
| 6.13 | Rydde dev-databasen til innsendt-soeknad for V10–V13 fra stabelen, og stoppe deploy av stabelen til dev | pe | – | – |

Spesifikasjonen for steg 6 og oppsummeringen oppdateres i `spesifikasjon.md` før 6.8 starter (B6).

## Toggle og rollback

Ny Unleash-toggle `pensjon-etterlatte.innsendt-soeknad.forlenget-oms-vedlegg`, standard av. Den er på i development fra 2026-12-09. Enumen heter fortsatt `VedleggToggle.UTVIDET_OMS_VEDLEGG` til navnet endres. Etter B16 avhenger den ikke av prosesseringstogglen.

- UI viser opplasting bare når togglen er på. Ellers vises dagens tomme steg.
- Backend avviser opplasting med 404 når togglen er av. Henting og sletting virker alltid.
- Vedleggsmodulen finnes bare når `VEDLEGG_BUCKET` er satt. Prod-manifestet har ikke variabelen før 6.11.
- Slå ikke på togglen i et miljø før behandling-kafka med 6.6 er deployet der. Ellers journalføres søknaden uten vedleggene, og filene slettes etter arkivering.
- Opplastingshandleren i node-serveren finnes i alle UI-appene. Uten vedleggsmodul eller med togglen av svarer innsendt-soeknad 404, og node-serveren sender svaret videre.
- Rollback: Slå av togglen. Vedlegg på kladder slettes når kladden utløper. Innsendte søknader går gjennom Kafka som før og journalføres med vedleggene. Rull ikke tilbake behandling-kafka så lenge det finnes innsendte vedlegg som ikke er journalført.

## Observerbarhet

- `etterlatte_vedlegg_opplasting_total{resultat}` med `ok`, `utilgjengelig` og avvisningskodene i små bokstaver (finnes fra 6.4)
- `vedlegg_skanning_sekunder` (histogram)
- `etterlatte_vedlegg_skal_slettes` og `etterlatte_vedlegg_skal_slettes_eldste_sekunder` (finnes fra 6.5)
- alder på eldste innsendte vedlegg som ikke er journalført

Alarmer:

- ClamAV feiler på mer enn 5 % av forsøkene i 10 minutter
- vedlegg har ventet på sletting i mer enn 24 timer
- innsendt vedlegg er ikke journalført etter 24 timer

## Tester

- Enhetstester for filkontroll: falsk PDF med feil endelse, kryptert PDF, PDF med JavaScript, PNG med GPS i EXIF (skal forsvinne) og for store filer.
- ClamAV-klient mot Ktors `MockEngine`: `OK`, `FOUND`, 503 og timeout. Alt annet enn `OK` skal avvise fila.
- GCS-klient og token fra metadataserveren mot `MockEngine`.
- Integrasjonstester med Postgres i Testcontainers og en lager i minnet:
  - eierskap: annen brukers id gir 404
  - kladd fra en annen `kilde` gir 404
  - vedlegg bruker har fjernet, forblir `SKAL_SLETTES` ved innsending, og resten blir `INNSENDT` (6.5)
  - innsending med vedlegg låser dem, og Kafka-meldingen har referansene (6.5)
  - M2M-endepunktet gir PDF bare for `INNSENDT`-vedlegg på riktig søknad, og avviser andre apper (6.6)
  - `JournalpostSkrevet` markerer for sletting, og jobben sletter objekt og rad (6.6)
- I sb: `JournalfoerSoeknadService` bygger journalpost med vedleggene, også for ukjent bruker, og journalfører ingenting når hentingen feiler (6.6).
- UI: vitest for mapping og validering, Cypress med axe for steg 6.
- Node-server: `node:test` mot falsk innsendt-soeknad for strømming, headere, grenser, feil og logging (6.7)
- Lokalt: utvid `runLokalt` med fake ClamAV og bucket i minnet.

## Åpne spørsmål

Legges inn i `beslutninger.md` som Å14–Å18.

- **Å14 Hvilke dokumenter og hvilke valg?** Hvilke dokumenttyper trengs for utdanning og tiltak? Er vedlegg påkrevd, eller kan bruker velge «sender senere» eller «har sendt før»? Hva skjer med ettersending?
- **Å15 Arkivering:** Hvilken brevkode og dokumentkategori skal søknaden og vedleggene ha? Godtar dokarkiv PDF i `ARKIV`-varianten, eller kreves PDF/A? Hvor stor kan én journalpost-request være?
- **Å16 Kryptering og myk sletting:** Skal vi kryptere i appen i tillegg til GCS? Hva er soft delete-policyen på Nais-buckets, og er den akseptabel?
- **Å17 Grenser:** Størrelse per fil, antall og total per søknad.
- **Å18 Stoppet journalføring:** Hvor lenge kan innsendte vedlegg ligge hvis Gjenny ikke journalfører? Livssyklusregelen sletter dem etter 30 dager, og da er de borte før de er arkivert.
