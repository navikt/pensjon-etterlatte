# Veikart – utvidet omstillingsstønad

Felles oversikt over hva som skal gjøres for søknaden om utvidet (forlenget) omstillingsstønad, og hva som er gjort. Arbeidet går på tvers av tre repoer. Fase 5 (mottak via prosessering) berører i tillegg `efterlatte-prosessering` og `efterlatte-verktoy`.

**Vedlegg før prosessering (B16, 2026-12-10).** Det er to løp. Det ene er at bruker kan dokumentere utdanning eller tiltak ved å laste opp vedlegg som havner i Gjenny (fase 6). Det andre er nytt søknadsmottak med prosessering (fase 5). Vi tar dem hver for seg og vedleggene først, gjennom dagens Kafka-løp. Fase 5 er parkert. Koden ligger på branchene, men skal ikke merges før vedleggene er i prod.

**Single source of truth:** Dokumentasjonen ligger på pe-branchen `forlenget-oms-vedlegg`. Branchen holdes i live og merges ikke (B17). Dokumentasjonen på `main` og på stabelbranchene (`utvidet-oms-*`) er utdatert.

Agenten, dokumentasjonen og statusskriptet ligger i `pensjon-etterlatte`. Etter B12 eier innsendt-soeknad mottakskjeden, så fase 5 blir også dokumentert her. En eventuell senere flytting ved arbeid på behandlingsløpet (B7) vurderes separat. Gjennys domenekontekst og agenten `gjenny-ekspert` blir i saksbehandling.

| Fil | Brukes til |
|-----|-----------|
| `veikart.md` (denne) | Hva skal gjøres, i hvilken rekkefølge, og hvor står vi |
| [`beslutninger.md`](beslutninger.md) | Hvorfor ting er løst som de er, og hva som ikke er avklart ennå |
| [`spesifikasjon.md`](spesifikasjon.md) | Hvordan søknaden skal oppføre seg: felt, tekster, validering og kontrakt |
| [`vedlegg.md`](vedlegg.md) | Teknisk plan for fase 6: opplasting, virusskanning, lagring, journalføring i Gjenny og sletting av vedlegg (Å4, B16) |
| [`prosessering.md`](prosessering.md) | Parkert (B16). Teknisk plan for fase 5: mottaket i innsendt-soeknad som tasks, Gjenny-grenseflate og drift fra efterlatte-verktoy |
| [`../agents/utvidet-oms.md`](../agents/utvidet-oms.md) | Agent som jobber ut fra disse filene og holder dem oppdatert |

**Status ligger i Favro.** Veikartet lenker til kortene og viser milepæler. Status per kort skal ikke vedlikeholdes to steder.

Statusoversikt over branchene: `.github/scripts/utvidet-oms-status.sh [--fetch]`

**Navn:** Søknaden skal hete «forlenget omstillingsstønad» (`forlenget-oms`) og ikke «utvidet». Apper, brancher, pakker, enumer og denne mappen beholder «utvidet» til det tas som en egen oppgave. Nye ting som er tungvinte å endre navn på senere, som Unleash-toggler, bruker «forlenget» fra 2026-12-09.

### Komme i gang
- **I pensjon-etterlatte:** Start `copilot` fra en worktree av `forlenget-oms-vedlegg`, og velg agenten `utvidet-oms` med `/agent` (B17).
- **Kodearbeid:** Lag kodebranchen fra `main` i en egen worktree, for eksempel `git worktree add ../pensjon-etterlatte-<navn> -b <branch> origin/main`, og legg den til med `/add-dir`. Dokumentasjonen skal ikke med i kode-PR-er.
- **Arbeid i felles eller saksbehandling:** Start agenten fra `pensjon-etterlatte`, og kjør `/add-dir ../pensjon-etterlatte-felles` eller `/add-dir ../pensjon-etterlatte-saksbehandling` etter behov.
- **Fase 5 (prosessering, parkert):** Legg i tillegg til `/add-dir ../efterlatte-prosessering` og `/add-dir ../efterlatte-verktoy`, og be agenten lese `prosessering.md`.
- Si for eksempel «Hvor står vi?» eller «Ta neste arbeidspakke».

---

## Mål

Brukere som allerede har omstillingsstønad skal kunne søke om å forlenge stønaden i inntil 2 år når de tar utdanning eller deltar i arbeidsrettet tiltak. Søknaden skal fungere som de andre søknadene våre, men bare inneholde det den trenger.

## Flyt på tvers av repoene

```
utvidet-omstillingsstoenad-ui (pe)
  └─ etterlatte-node-server (pe) ─ BFF
       └─ innsendt-soeknad (pe) ─ lagrer kladd/søknad, publiserer soeknad_innsendt
            └─ Kafka-rapid
                 └─ NySoeknadRiver (sb, etterlatte-behandling-kafka)
                      ├─ finner/oppretter OMS-sak
                      ├─ journalfører (PDF fra ey-pdfgen i felles)
                      └─ oppretter oppgave (midlertidig, se B4)
Kontrakt: UtvidetOmstillingsstoenad i pensjon-etterlatte-felles/common
```

Diagrammet over viser dagens mottak, og vedleggene skal gå samme vei (B16). Bruker laster opp i steg 6 gjennom node-serveren til innsendt-soeknad, som lagrer filene i en bucket. Søknaden på Kafka har bare referanser til vedleggene. `NySoeknadRiver` henter PDF-ene fra innsendt-soeknad med maskintoken og legger dem i samme journalpost som søknaden. Når journalposten er bekreftet, sletter innsendt-soeknad filene. Se [`vedlegg.md`](vedlegg.md).

Fase 5 (parkert) flytter mottaket til en task-kjede i innsendt-soeknad (B12). Se [`prosessering.md`](prosessering.md).

`pe` = pensjon-etterlatte, `sb` = pensjon-etterlatte-saksbehandling, `felles` = pensjon-etterlatte-felles, `lib` = efterlatte-prosessering, `vt` = efterlatte-verktoy

## Aktive brancher

| Repo | Branch | PR | Innhold |
|------|--------|----|---------|
| pe | `forlenget-oms-vedlegg` | – (merges ikke) | Her ligger dokumentasjonen og agenten (B17). Holdes i live, merges ikke. Laget fra `main` 2026-12-10. Bare dokumentasjon. |
| pe | `forlenget-oms-vedlegg-bucket` | [#2658](https://github.com/navikt/pensjon-etterlatte/pull/2658) (merget) | F1: tom bucket i `dev.yaml`. Merget 2026-12-23. Branchen kan slettes. |
| pe | `forlenget-oms-vedlegg-clamav` | [#2659](https://github.com/navikt/pensjon-etterlatte/pull/2659) (merget) | F2: `ClamAvKlient` med tester og outbound til ClamAV. Merget 2026-12-23 etter review: `Virusskanner` er fjernet, og typene heter `scanResultat`, `CleanFil`, `scanFil` og `interpret`. Ingen kode kaller klienten ennå. Branchen kan slettes. |
| pe | `forlenget-oms-vedlegg-filkontroll` | PR i review (Nav-32647) | F3: `Filkontroll.kt`, `PdfKonverterer`, `VedleggLager` og PDFBox. Ingen kode kaller dette ennå. Endret etter review (`2d481f7c`): `VedleggGrenser` heter `VedleggConfig`, `skanneTimeout` heter `scanneTimeout`, `Avvisning.FOR_MANGE` heter `FOR_MANGE_FILER`, GCS- og token-URL-ene er faste konstanter, nettverksfeil blir `VedleggLagerFeil`, og ugyldige tokensvar fra metadataserveren avvises. |
| pe | `forlenget-oms-vedlegg-modul` | Draft-PR (Nav-32647) | F4: opplasting (tabell, tjeneste, endpoints, Unleash og lokal kjøring). Siste commit `611251d0` (2026-12-15). Ligger bak `main` og er ikke tilpasset endringene fra review av F2 og F3. Se F4 i PR-planen. |
| pe | `forlenget-oms-skjema-prosessering` | [#2633](https://github.com/navikt/pensjon-etterlatte/pull/2633) (lukket) | PR 0 med skjema og prosesseringsbibliotek (`ffc3b144`). Forkastet etter B16. PR-en er lukket uten merge. |
| pe | `utvidet-oms-mottak-prosessering` → `…-vedlegg-innsendt-soeknad` → `…-vedlegg-kobling` → `…-vedlegg-node-server` | – | Den stablede branchen. Parkert, og brukes som kilde for kode. Se [Hva er gjort](#hva-er-gjort-kartlagt-2026-12-10). Skal ikke deployes til dev etter at dev-databasen er ryddet (6.13). |
| pe | `utvidet-oms-retry-per-type` | – | Oppdaterer veikart og prosesseringsplan for 5.0, 5.2, 5.3 og 5.11, samt status for PDF-malen. Lokale endringer, uten commit eller PR. |
| lib | `utvidet-oms-feilmelding-endringstid` | ikke kontrollert | Nav-31931, 5.2: siste feilmelding og endringstid på tasks. Committet og pushet 2026-11-10, inkludert merge med `main` (`14d4e3f`). Om PR-en er opprettet eller merget, er ikke bekreftet. Se 5.2. |
| lib | `utvidet-oms-retry-per-type` | ikke kontrollert | 5.3: retry per task-type. Committet og pushet til `origin/utvidet-oms-retry-per-type` (`a7dd092`). Release og merge er ikke kontrollert. |
| sb | `utvidet-oms-mottak-innsendt-soeknad` | – | 5.10: kontrakt i saksbehandling-common, ruter i etterlatte-api og behandling, V365. Pushet, uten PR. Parkert. |
| felles | `utvidet-oms-pdfgenrs-innsendt-soeknad` | – | 5.11: innsendt-soeknad i dev-inbound for ey-pdfgenrs. Pushet, uten PR. Parkert. |
| vt | `innsendt-soeknad-prosessering` | – | 5.14: innsendt-soeknad i `apper.ts`, dev-nettverk og dokumentasjon. Pushet, uten PR. Parkert. |
| sb | `utvidet-oms-felles-journalfoering` | [#9049](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9049) | Erstattet av B12. Lukket av utvikleren, kontrollert 2026-11-30. PDF-endringene i #9045 beholdes. |
| felles | `utvidet-oms-journalfoering-tilgang` | [#642](https://github.com/navikt/pensjon-etterlatte-felles/pull/642) | Erstattet av B12. Lukket av utvikleren, kontrollert 2026-11-30. |

Merget: felles `utvidet-omstillingsstoenad-kontrakt` ([#620](https://github.com/navikt/pensjon-etterlatte-felles/pull/620)) gir `common` `2026.10.09-12.12.efc9bddf6546`. Mottaket er merget i pe ([#2531](https://github.com/navikt/pensjon-etterlatte/pull/2531)) og sb ([#8971](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/8971)), og steg 5 Inntekt i [#2558](https://github.com/navikt/pensjon-etterlatte/pull/2558). Planen for fase 5 er merget i pe ([#2596](https://github.com/navikt/pensjon-etterlatte/pull/2596)), lib ([#52](https://github.com/navikt/efterlatte-prosessering/pull/52)), vt ([#20](https://github.com/navikt/efterlatte-verktoy/pull/20)) og sb ([#9039](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9039), bare en peker). Innsendingen er merget i pe ([#2584](https://github.com/navikt/pensjon-etterlatte/pull/2584)). Planoppdateringen for 5.2 er merget i pe ([#2598](https://github.com/navikt/pensjon-etterlatte/pull/2598)), og repotilgangen i statusskriptet i [#2597](https://github.com/navikt/pensjon-etterlatte/pull/2597).

Merget og fjernet fra tabellen (kontrollert 2026-12-09): ansatt-ingress [#2599](https://github.com/navikt/pensjon-etterlatte/pull/2599) (Nav-32026), skjelett [#2540](https://github.com/navikt/pensjon-etterlatte/pull/2540), Personopplysninger [#2551](https://github.com/navikt/pensjon-etterlatte/pull/2551) (NAV-31511), Situasjonen din i dag og Utdanning og tiltak [#2559](https://github.com/navikt/pensjon-etterlatte/pull/2559) (NAV-31514) og småfikser [#2605](https://github.com/navikt/pensjon-etterlatte/pull/2605) (NAV-32076).

Oppdater tabellen når en branch merges eller en ny startes.

### Hva er gjort (kartlagt 2026-12-10)

Kartlagt fra `git log` og diffene på branchene 2026-12-10. «Deployet» betyr deployet til dev. Ingenting av dette er i prod.

Utvikleren bekreftet 2026-12-10 at `main` ble deployet til dev, og at dev-databasen til `innsendt-soeknad` deretter ble ryddet (6.13).

**Vedlegg (fase 6):**

| Pakke | Hvor | Status | Kan brukes uten prosessering? |
|---|---|---|---|
| 6.3 Bucket og ClamAV i dev | pe `utvidet-oms-vedlegg-innsendt-soeknad` (`e19e0a44`) | Deployet. Bucketen finnes. | Ja. `dev.yaml` må tas uten `SOEKNAD_MOTTAK_PROSESSERING`, `PROSESSERING_ROLLE_GROUPID` og resten fra fase 5. Gjort i F1, F2 og F4 (se PR-planen). |
| 6.4 Vedleggsmodul (V13, filkontroll, ClamAV, PDF, GCS, API) | samme commit | Deployet. Opplasting fra node-serveren til bucketen virker i dev. | Stort sett. `VedleggKonfig`, `ApplicationContext`, `LokalMottak` og README refererer til prosessering. Migreringen må hete `V10__vedlegg.sql`. Toggle-navnet ble endret i `b6e632b8` på node-server-branchen. Gjort i F2–F4 (se PR-planen). |
| 6.5 Kobling til søknaden, opprydding og EXIF | pe `utvidet-oms-vedlegg-kobling` (`0384b09e`) | Pushet, ikke deployet | Delvis. Den tvinger `PROSESSERING` og avviser vedlegg i Kafka-løpet. Det må fjernes. Låsing, sletting ved kladdsletting og utløp, `VedleggOppryddingJobb` og EXIF kan gjenbrukes. Berører `SoeknadDao`, `SoeknadService` og `MottakProsessering.kt`. |
| 6.6 Journalføring av vedlegg | – | Ikke startet. Planlagt i T2 før B16. | Skrives på nytt i Gjenny (`JournalfoerSoeknadService`). |
| 6.7 Node-server og ingress | pe `utvidet-oms-vedlegg-node-server` (`c0fa07af`) | Deployet (UI-appen). `yarn test` 23/23 og bygg grønt på en eksport mot `main` 2026-12-10. | Ja, helt uavhengig. Kan gå rett på `main`. |
| 6.1, 6.2, 6.8, 6.12 | – | Ikke startet | – |
| Unleash-toggle | `pensjon-etterlatte.innsendt-soeknad.forlenget-oms-vedlegg` | På i development | Ja. Krav om prosessering fjernes i koden. |

**Prosessering (fase 5, parkert):**

| Pakke | Hvor | Status |
|---|---|---|
| 5.2, 5.3 | lib `utvidet-oms-feilmelding-endringstid`, `utvidet-oms-retry-per-type` | Pushet. Merge og release er ikke kontrollert. |
| 5.6–5.9, 5.11–5.13 | pe `utvidet-oms-mottak-prosessering` (`69a424e4`) | Pushet og deployet til dev med `SOEKNAD_MOTTAK_PROSESSERING=aktivert`. Migreringene V10, V11, gcp-V12 og V13 er kjørt i dev-databasen. |
| 5.10 | sb `utvidet-oms-mottak-innsendt-soeknad` | Pushet, uten PR |
| 5.11 | felles `utvidet-oms-pdfgenrs-innsendt-soeknad` | Pushet, uten PR |
| 5.14 | vt `innsendt-soeknad-prosessering` | Pushet, uten PR |
| PR 0 (skjema i `main`) | pe `forlenget-oms-skjema-prosessering`, #2633 | Forkastet |
| Blokkert av | Å9 (prod) og Å11 (dokarkiv for innsendt-soeknad) | Åpne |

### Plan for PR-er: vedlegg først

Alle PR-er lages fra `main`. Kode fra stabelen hentes med `git checkout <commit> -- <stier>` og ryddes for prosessering. Ingen stabelbranch merges.

| # | PR | Repo | Innhold | Avhenger av |
|---|----|------|---------|-------------|
| A | Dokumentasjon (utgår) | pe | Dokumentasjonen bor på `forlenget-oms-vedlegg` og merges ikke (B17) | – |
| B | 6.7 Node-server og ingress | pe | `c0fa07af` på `main` | – |
| C | 6.12 Oppgaven viser alle dokumenter | sb | `TilleggsinformasjonOppgaveModal` | – |
| D | 6.1 Kontrakt og 6.2 PDF-mal | felles | `VedleggReferanse`, `Dokumenttype`, feltet i `UtvidetOmstillingsstoenad` og «Dokumenter» i malen. Ny `common`-versjon. | Å14 |
| E | 6.13 Rydde dev-databasen (utført) | – | SQL i [`vedlegg.md`](vedlegg.md#rydde-dev-databasen). Ingen kode. | – |
| F1 | 6.3 Tom bucket i dev | pe | Bare bucketen i `dev.yaml`. Appen bruker den ikke ennå. ✅ [#2658](https://github.com/navikt/pensjon-etterlatte/pull/2658), merget 2026-12-23. | E |
| F2 | 6.4 ClamAV-klient | pe | `ClamAvKlient` med tester og outbound til ClamAV. Ingen kode kaller klienten. ✅ [#2659](https://github.com/navikt/pensjon-etterlatte/pull/2659), merget 2026-12-23. | – |
| F3 | 6.4 Filkontroll, PDF og lager | pe | `Filkontroll.kt` (`VedleggConfig`, `Avvisning`, `VedleggAvvist`), `PdfKonverterer`, `VedleggLager` (GCS) og PDFBox. Ingen kode kaller dette. 🚧 I review på `forlenget-oms-vedlegg-filkontroll`. | – |
| F4 | 6.3 og 6.4 Opplasting av vedlegg | pe | `V10__vedlegg.sql`, `VedleggDao`, `VedleggService`, `/api/vedlegg`, Unleash, endringer i `SoeknadDao` og `Application`, resten av `dev.yaml` og lokal kjøring. Draft-PR på `forlenget-oms-vedlegg-modul` (Nav-32647). Når F3 er merget: merge `main` og ta navnene fra review (`scanResultat`, `CleanFil`, `scanFil`, `VedleggConfig`, `scanneTimeout`, `FOR_MANGE_FILER`). Uten `Virusskanner` må `VedleggService` ta `ClamAvKlient` direkte, og `VedleggIntegrationTest` må fake ClamAV over HTTP (`MockEngine`) i stedet for lambdaen `skanning`. `GcsVedleggLager` og `MetadataserverToken` har ikke lenger URL-parametere. | E, F1, F2, F3 |
| G | 6.5 Kobling til søknaden | pe | Fra `0384b09e` uten mottaksflyt. Referansene i søknaden kontrolleres mot tabellen. | D, F4 |
| H | 6.6 Journalføring i Gjenny | pe, sb | M2M-endepunkt og sletting etter `ARKIVERT` i pe. Henting og journalføring i sb. Nais-tilgang begge veier. | D, G, Å15 |
| I | 6.8 Steg 6 i UI | pe | Aksel `FileUpload` og oppsummering | D, B |
| J | 6.10 Ende-til-ende i dev, deretter 6.11 prod | alle | – | H, I, C |

- **B, C og D kan starte nå** og reviewes parallelt.
- **Prod.** Merge til `main` deployer til prod. F, G og H er av i prod fordi `VEDLEGG_BUCKET` ikke er satt i prod-manifestet. Flyway kjører likevel `V10__vedlegg.sql` i prod. Den bare legger til en tabell.
- **Rekkefølge mellom pe og sb i H.** sb kan deployes først, fordi søknader uten vedlegg går som før. Slå ikke på togglen før begge er ute.
- **Fase 5 senere.** Når vedleggene er i prod, planlegges prosessering på nytt fra `main`. Migreringene får da nye numre etter vedleggsmigreringen. Den gamle PR-planen for stabelen står i git-historikken til denne filen.

---

## Faser og arbeidspakker

Status: ✅ ferdig · 🚧 pågår · ⏳ ikke startet · ⛔ blokkert (se beslutninger)

### Fase 0 – Oppsett

| # | Arbeidspakke | Repo | Favro | Status |
|---|--------------|------|-------|--------|
| 0.1 | Veikart, beslutninger, spesifikasjon, agent og statusskript | sb | – | ✅ [#8974](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/8974) |
| 0.2 | Flytte agent, dokumentasjon og statusskript til søknadsrepoet (B7) | pe, sb | | ✅ [#2549](https://github.com/navikt/pensjon-etterlatte/pull/2549), [#8978](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/8978) |

### Fase 1 – Kontrakt og PDF

| # | Arbeidspakke | Repo | Favro | Status |
|---|--------------|------|-------|--------|
| 1.1 | Kontrakt v1 (`UtvidetOmstillingsstoenad`, `GjenlevendeUtvidetOMS`, `SoeknadType`) | felles | NAV-31301 | ✅ [#620](https://github.com/navikt/pensjon-etterlatte-felles/pull/620) |
| 1.2 | Avklare avvik mellom Figma og kontrakt (Å1, Å2, Å5). Justere kontrakt og eksempler ved behov, og publisere en ny versjon. | felles | | ⏳ |
| 1.3 | Bumpe `common` til `2026.10.09-12.12.efc9bddf6546` i pe og sb | pe, sb | NAV-31200 | ✅ merget med 2.1 og 2.3 |
| 1.4 | PDF-mal `utvidet_omstillingsstoenad_v1` (mal og testdata) | felles | | ✅ [#640](https://github.com/navikt/pensjon-etterlatte-felles/pull/640). Prod-manifest for ey-pdfgenrs er merget i [#641](https://github.com/navikt/pensjon-etterlatte-felles/pull/641). Gjenny bruker pdfgenrs for utvidet OMS uten toggle, merget i sb [#9045](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9045). |

### Fase 2 – Backend

| # | Arbeidspakke | Repo | Favro | Status |
|---|--------------|------|-------|--------|
| 2.1 | innsendt-soeknad tar imot den nye søknadstypen (adressebeskyttelse og fixtures) | pe | NAV-31200 | ✅ [#2531](https://github.com/navikt/pensjon-etterlatte/pull/2531) |
| 2.2 | Mock i node-server for `har-loepende-sak`, person og kladd | pe | | ✅ Kom med [#2540](https://github.com/navikt/pensjon-etterlatte/pull/2540) og [#2560](https://github.com/navikt/pensjon-etterlatte/pull/2560) (`har_sak`), kontrollert 2026-12-09. Mock for vedlegg kommer med 6.7. |
| 2.3 | Mottak i Gjenny: journalføring og oppgave | sb | NAV-31200 | ✅ [#8971](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/8971). Journalføringen krever 1.4. Erstattes av fase 5. |
| 2.4 | Behandlingsløp i Gjenny (revurdering?) | sb | | ⛔ Å8 |

### Fase 3 – Søknaden (`apps/utvidet-omstillingsstoenad-ui`)

Én PR per arbeidspakke. Hver pakke har i18n (nb/nn/en), validering og vitest-tester. Spesifikasjonen er fasit for felt, tekster og regler.

| # | Arbeidspakke | Favro | Status |
|---|--------------|-------|--------|
| 3.0 | Skjelett for appen: forside, kvittering, kladd, i18n, nais dev og workflow | NAV-31459 | ✅ [#2540](https://github.com/navikt/pensjon-etterlatte/pull/2540) |
| 3.0a | Ansatt-ingress i dev | Nav-32026 | ✅ [#2599](https://github.com/navikt/pensjon-etterlatte/pull/2599) |
| 3.1 | Grunnmur: stegdefinisjon og ruter, fremdrift, Forrige/Neste/Avbryt, react-hook-form per steg, lagring ved stegbytte, frontendmodell og mapping til kontrakten (testet mot eksempel-JSON fra felles) | | ✅ Ligger på `main` (kontrollert 2026-12-09). PR-en er ikke kartlagt, sannsynligvis [#2551](https://github.com/navikt/pensjon-etterlatte/pull/2551). |
| 3.2 | Steg 1 Introside: sjekk av sak, to varianter, samtykke | NAV-31199 | ✅ [#2550](https://github.com/navikt/pensjon-etterlatte/pull/2550) (oppdatert mot Figma). Nynorsk og engelsk tekst er foreløpig KI-generert og ikke språkvasket. |
| 3.3 | Steg 2 Personopplysninger | NAV-31511 | ✅ [#2551](https://github.com/navikt/pensjon-etterlatte/pull/2551) |
| 3.4 | Steg 3 Situasjonen din i dag | NAV-31514 | ✅ [#2559](https://github.com/navikt/pensjon-etterlatte/pull/2559) |
| 3.5 | Steg 4 Utdanning og tiltak | NAV-31514 | ✅ [#2559](https://github.com/navikt/pensjon-etterlatte/pull/2559), med validering, kladd, nb/nn/en, kontraktmapping og axe-tester. Småfikser etter Figma i [#2605](https://github.com/navikt/pensjon-etterlatte/pull/2605). |
| 3.6 | Steg 5 Inntekt | NAV-31515 | ✅ [#2558](https://github.com/navikt/pensjon-etterlatte/pull/2558), med validering, nb/nn/en, enhetstester og responsive Cypress-tester med axe. Ny ingress, feilmeldinger og tegntellertekster på nynorsk og engelsk er foreløpig KI-generert og ikke språkvasket. ReadMore-tekstene er hentet fra OMS. |
| 3.7 | Steg 6 Dokumentasjon (tom side inntil videre) | | ⏳ Å4. Opplasting planlegges som 6.8, se [`vedlegg.md`](vedlegg.md). |
| 3.8 | Steg 7 Oppsummering og innsending | NAV-31517, NAV-31904 | ✅ Oppsummeringen er merget i [#2573](https://github.com/navikt/pensjon-etterlatte/pull/2573), og innsendingen i [#2584](https://github.com/navikt/pensjon-etterlatte/pull/2584), med lasting, feilhåndtering og navigasjon til kvittering. |
| 3.9 | Steg 8 Kvittering etter Figma | | ⏳ |
| 3.10 | Cypress-flyt og axe gjennom hele søknaden | | ⏳ |

Inntektssteget endres gradvis etter den nye skissen. Begge år vises i egne lyseblå seksjoner med blå venstrekant. Opplysningen om norske kroner står i ingressen, uten å gjentas under utenlandsinntekt. Fra og med 1. oktober til og med 31. desember vises også «Forventet inntekt neste år», med separate felt, påkrevde svar før Neste, kladdlagring og oppsummering. Ufullstendige svar kan fortsatt lagres med Forrige og Avbryt. Utenfor perioden skjules neste års seksjon, og disse verdiene fjernes ved lagring av inntektssteget.

I oppsummeringen ligger begge år som separate grupper under én «Inntekt»-seksjon, etter Aksels mønster for grouped answers i `FormSummary`. Seksjonen har én felles «Endre svar»-lenke. Datostyringen og hvilke svar som vises, er uendret.

Kontrakten med `inntektNesteAar: ForventetInntektTilNesteAar? = null` er publisert med taggen `common.2026.11.27-12.04.24b609e286d5`. Dagens `inntekt` er uendret, og eksisterende søknader kan fortsatt leses. Frontendmappingen sender neste års inntekt bare i oktober–desember, med påkrevde svar, normaliserte beløp og spørsmål på nb/nn/en. Versjonskatalogene i pe og sb er oppdatert lokalt til den publiserte versjonen.

Typst-malen i `ey-pdfgenrs` er utvidet lokalt med en egen bolk for neste år, basert på innholdet i søknaden. Når begge år finnes, har de egne overskrifter på nb/nn/en. Eldre søknader uten feltet eller med `null` beholder dagens PDF. PDF-testene kompilerer PDF/UA-1 og kontrollerer begge år, skjulte oppfølgingssvar, nullbeløp og lange fritekstsvar. Mottaket og Gjennys PDF-klient har fått regresjonstester for at neste års inntekt bevares. Gradle-kjøringen er fortsatt blokkert av daemon-tilkoblingen. Oppdatert `ey-pdfgenrs`, mottak og Gjenny må deployes; innsending til journalført PDF er ikke verifisert i dev.

Kontrakttestene dekker eldre søknader uten feltet, eksplisitt `null` og serialisering/deserialisering med begge år. Lokal kjøring er blokkert av `Could not connect to the Gradle daemon`, også med `--no-daemon`. Frontendtestene dekker kontraktmapping og innsending av begge år på nb/nn/en.

Cypress-testene i `apps/utvidet-omstillingsstoenad-ui/cypress/e2e/inntekt_neste_aar.cy.js` dekker datogrenser over flere år, standardverdier, påkrevde svar, ugyldig beløp, oppfølgingsfelt, kladdlagring, gjenopptakelse etter reload, oppsummering og axe. Testene bruker fast dato og mockede API-kall, uten egne varianter for skjermstørrelser. Kjør fra appmappen med `yarn cy:test --spec cypress/e2e/inntekt_neste_aar.cy.js` mens frontend kjører på port 5173. Nettleserkjøringen er foreløpig ikke bekreftet: lokal oppstart av Cypress ble blokkert av `spawn EPERM`.

### Fase 4 – Ende-til-ende og prod

| # | Arbeidspakke | Repo | Favro | Status |
|---|--------------|------|-------|--------|
| 4.1 | Ende-til-ende-test i dev: søknad → journalpost → oppgave i Gjenny | alle | | ⏳ Gjennom Kafka-løpet. Med vedlegg er dette 6.10. |
| 4.2 | Prodklargjøring: feature toggle, prod-nais, inngang fra nav.no | pe | | ⛔ Å9 |

### Fase 5 – Mottak via prosessering

> **Parkert (B16, 2026-12-10).** Fase 5 tas opp igjen når vedleggene er i prod. Statusen under er slik den var da arbeidet stoppet. Koden ligger på branchene i [Hva er gjort](#hva-er-gjort-kartlagt-2026-12-10).

Innsendt-soeknad kjører mottakskjeden med prosessering i sin egen database (B12). Gjenny eier avgjørelsene om sak, oppgave og behandling. Kjeden styres fra `efterlatte-verktoy`. Gjelder først utvidet OMS i dev.

B12 erstatter plasseringen fra B8–B11 og planen bak sb #9049/felles #642. Numrene 5.0–5.16 beholdes, men 5.6–5.16 er revidert. Tidligere gjennomført arbeid i behandling betyr ikke at den nye flyten er implementert. Detaljer, avhengigheter, testkrav og rollback står i [`prosessering.md`](prosessering.md).

| # | Arbeidspakke | Repo | Favro | Status |
|---|--------------|------|-------|--------|
| 5.0 | Plan, veikart, beslutninger og pekere i alle fire repoer | pe, sb, lib, vt | | 🚧 B12 og ny plan er oppdatert lokalt 2026-11-27, ikke committet. Opprinnelig plan er merget via pe #2596, lib #52, vt #20 og sb #9039. |
| 5.1 | L1: Stegets JDBC-connection tilgjengelig for vertskode | lib | | ✅ [#53](https://github.com/navikt/efterlatte-prosessering/pull/53), bekreftet i lokal `main`. |
| 5.2 | L2: `siste_feilmelding` og `sist_endret_tid` i biblioteket | lib | [Nav-31931](https://favro.com/organization/98c34fb974ce445eac854de0/a64c6aad9b0d61ef6c0290bd?card=Nav-31931) | ✅ Med i publisert `1.20261127092401_73059d1` fra lib-`main`, kontrollert mot artefaktene 2026-11-27. PR-nummer er ikke kontrollert (lib-remote gir 403). |
| 5.3 | L3: Retry per task-type | lib | mangler | ✅ `RetryPolicy`/`TaskStep.retry` er med i `1.20261127092401_73059d1`. PR-nummer er ikke kontrollert. |
| 5.4 | L4: Steg kan stoppe med `MANUELL` (valgfri) | lib | | ⏳ Å12 |
| 5.5 | Release av biblioteket | lib | | ✅ `1.20261127092401_73059d1` (publisert 2026-11-27 fra `main`). Ingen ny release trengs. |
| 5.6 | P1: Bibliotek, task-skjema og motor i innsendt-soeknad | pe | | 🚧 Implementert lokalt (V10–V12, motor med samtidighet 2). Ikke deployet. CI fant ikke lib-pakkene med `GITHUB_TOKEN` (2026-12-09). Rettet til `READER_TOKEN` som i Gjenny, men ikke verifisert i CI. Biblioteket og V10–V13 går til `main` i PR 0 (`forlenget-oms-skjema-prosessering`), uten motor. |
| 5.7 | P2: Atomisk ferdigstilling, første task og varig valg av mottaksflyt | pe | | 🚧 Implementert lokalt med tester for rollback, samtidig start og uforanderlig flytvalg. |
| 5.8 | P3: Admin-API med OBO, rolle, tellinger, feil og operatørlogg | pe | | 🚧 Implementert lokalt med tester for rolle, maskintoken, tellinger, paginering og versjonskonflikt. Ekte OBO er ikke prøvd. |
| 5.9 | P4: Lokal fremdrift, journalpostreferanser og sikker sletting | pe | | 🚧 `soeknad_mottak` og sletteskjerming implementert lokalt. Opprydding etter fullføring venter på Å10. |
| 5.10 | G1: Journalføringskontekst og idempotent overlevering via Gjennys API | sb, ev. felles | | 🚧 Implementert i etterlatte-api og behandling (V365), med tester for retry, parallelle kall, motstridende innhold og rollback. Ikke deployet. |
| 5.11 | P5: Journalføring i innsendt-soeknad og dev-tilganger | pe, felles | [Nav-32022](https://favro.com/organization/98c34fb974ce445eac854de0/a64c6aad9b0d61ef6c0290bd?card=Nav-32022) | 🚧 Klienter og dev-manifest lokalt i pe; ey-pdfgenrs-inbound lokalt i felles. ⛔ Dokarkiv må pre-autorisere innsendt-soeknad (Å11). |
| 5.12 | P6: T1 hent kontekst, T2 journalfør, T3 overlever og fullfør lokalt | pe | | 🚧 Implementert lokalt som fire tasks (T4 publiserer kompatibilitetsevent og arkiverer). Testet mot mocket Gjenny, dokarkiv og ey-pdfgenrs. |
| 5.13 | P7: Ruting per søknad, gammel Kafka-flyt og eventkompatibilitet | pe, ev. felles | | 🚧 Implementert lokalt. Kompatibilitetseventet bevarer dagens varsel. ⛔ Å9 må bekrefte at varslingen skal videreføres før aktivering. |
| 5.14 | V1: Innsendt-soeknad som egen app i dashboardet | vt, pe | | 🚧 Registrert lokalt (`kontrakt`, mock, dev-nettverk). Ikke deployet eller prøvd mot ekte app. |
| 5.15 | V2: Driftsrutine, feiloppfølging og observerbarhet | vt, pe, sb | | ⏳ Feilmeldinger skiller system, men metrikker og driftsrutine mangler. |
| 5.16 | Ende-til-ende i dev, inkludert retry, tapt svar og toggle av under kjøring | alle | | ⏳ Scenarioene er prøvd lokalt mot fakes (`runLokalt`). Dev krever deployment, dokarkiv-tilgang og Å9. |

### Fase 6 – Vedlegg

Bruker laster opp vedlegg i steg 6. Innsendt-soeknad skanner og lagrer i egen bucket. Søknaden går gjennom Kafka som i dag, med referanser til vedleggene. Gjenny henter vedleggene og journalfører dem i samme journalpost som søknaden. Innsendt-soeknad sletter filene når journalposten er bekreftet (B16). Planen er gjennomgått mot koden 2026-12-09 og revidert 2026-12-10. Detaljer, alternativer og testkrav står i [`vedlegg.md`](vedlegg.md).

**Hele flyten og hva som er på plass (2026-12-10, etter B16):**

| Steg | Hva | Pakke | Status |
|---|---|---|---|
| 1 | Bruker laster opp i steg 6 | 6.8, 6.1 | ⏳ Bare via node-serveren i dev, ikke i søknadssteget. Venter på Å14. |
| 2 | Node-server strømmer til innsendt-soeknad | 6.7 | ✅ Virker i dev fra stabelen. Uavhengig av prosessering. |
| 3 | Skanning, PDF og lagring i bucket | 6.4 | ✅ Virker i dev fra stabelen. Må bygges fra `main` uten prosessering (F1–F4). |
| 4 | Innsending låser vedleggene, og søknaden går til Kafka med referansene | 6.5, 6.1 | 🚧 Låsingen finnes på stabelen, men sammen med krav om prosessering. Må skrives om (G). |
| 5 | Gjenny henter vedleggene og journalfører søknad og vedlegg i én journalpost | 6.6, 6.2 | ⏳ Ikke startet. Brevkode og kategori mangler (Å15). |
| 6 | Gjenny lager oppgave som i dag | – | ✅ Uendret (B4) |
| 7 | Saksbehandler ser vedleggene i Gjenny | 6.12 | 🚧 Dokumentoversikten viser dem uten endring. Oppgaven viser bare søknaden. |
| 8 | `JournalpostSkrevet` markerer filene, og jobben sletter dem fra bucketen | 6.6, 6.5 | 🚧 Jobben finnes på stabelen. Markeringen er ikke laget. |

Å11 (dokarkiv for innsendt-soeknad) er ikke lenger på kritisk vei for vedlegg, fordi Gjenny journalfører. Rekkefølgen for PR-ene står i [Plan for PR-er: vedlegg først](#plan-for-pr-er-vedlegg-først).

| # | Arbeidspakke | Repo | Favro | Status |
|---|--------------|------|-------|--------|
| 6.0 | Avklare Å14–Å18, oppdatere PVK og ROS | – | | ⏳ |
| 6.1 | Kontrakt: `VedleggReferanse` og felt i `UtvidetOmstillingsstoenad` | felles, pe, sb | | ⏳ Å14 |
| 6.2 | PDF-mal: seksjon «Dokumenter» | felles | | ⏳ |
| 6.3 | Bucket, ClamAV-outbound og ressurser i dev | pe | delvis | 🚧 Bucketen (F1, [#2658](https://github.com/navikt/pensjon-etterlatte/pull/2658)) og outbound til ClamAV (F2, [#2659](https://github.com/navikt/pensjon-etterlatte/pull/2659)) er merget 2026-12-23. Unleash-secret, env og ressurser kommer med F4 (draft-PR Nav-32647). Bucketen finnes i GCP (sjekket av utvikleren). |
| 6.4 | Vedleggsmodul i innsendt-soeknad: tabell, filkontroll, skanning, lagring, endpoints | pe | delvis | 🚧 ClamAV-klienten (F2, [#2659](https://github.com/navikt/pensjon-etterlatte/pull/2659)) er merget 2026-12-23. Filkontroll, PDF og lager (F3) er i review. Opplastingen (F4, draft-PR Nav-32647) må tilpasses navnene fra review før den kan merges. Se [Implementasjonsstatus for PR F](vedlegg.md#implementasjonsstatus-63-og-64-pr-f-2026-12-10). Fra stabelen: opplasting virker i dev (2026-12-10, bekreftet av utvikleren). Oppskriften står under «Prøving i dev» i [`vedlegg.md`](vedlegg.md). |
| 6.5 | Kobling til søknaden og sletting | pe | mangler | 🔁 Må skrives om uten mottaksflyt (G). Committet og pushet på `utvidet-oms-vedlegg-kobling` (`0384b09e`) etter B14, uten PR og ikke deployet. Låsing ved innsending, tvungen `PROSESSERING`, 422 uten motor, sletting ved kladdsletting og utløp, og oppryddingsjobb med metrikker. Prøvd med `runLokalt`. |
| 6.6 | Journalføring i Gjenny: M2M-endepunkt i pe, henting i `JournalfoerSoeknadService`, sletting etter `ARKIVERT` | pe, sb | | ⏳ Å15 |
| 6.7 | Strømmende opplasting i node-server, ingress-annotasjoner | pe | – | 🚧 Pushet på `utvidet-oms-vedlegg-node-server` (`c0fa07af`, B15), og UI-appen er deployet til dev. Handler, mock, `haproxy.org/timeout-server` og 23 tester i node-serveren, som også kjørte grønt i CI. Opplasting gjennom node-serveren virker i dev (2026-12-10). Mangler PR. Kan gå rett på `main` (B). |
| 6.8 | Steg 6 i UI med Aksel `FileUpload` | pe | | ⏳ Å14 |
| 6.9 | Metrikker, alarmer og driftsrutine | pe | | ⏳ |
| 6.10 | Ende-til-ende i dev | alle | | ⏳ |
| 6.11 | Prod: replikaer, manifest og toggle | pe | | ⏳ Prod for selve søknaden (4.2, Å9) må være avklart |
| 6.12 | Gjenny: oppgaven viser alle dokumentene i journalposten | sb | | ⏳ `TilleggsinformasjonOppgaveModal` viser bare `dokumenter[0]`. Kan lages nå, uavhengig av resten. |
| 6.13 | Rydde dev-databasen for V10–V13 fra stabelen | – | | ✅ Utført 2026-12-10, bekreftet av utvikleren. Stabelen skal ikke deployes til dev igjen. |

### Avhengigheter

```
1.4 → 2.3 (journalføring feiler uten PDF-mal)
1.2 → ny common-versjon → bump i pe og sb (bare hvis kontrakten endres)
3.1 → 3.2 … 3.9 → 3.10
2.2 → 3.2
1.2 → 3.8 (mapping må treffe endelig kontrakt)
2.1 + 2.3 + 3.8 → 4.1
5.1 + 5.2 + 5.3 → 5.5 → 5.6
5.6 → 5.7 → 5.9
5.9 + 5.10 + 5.11 → 5.12 → 5.13
5.6 → 5.8 → 5.14
5.12 + 5.13 + 5.14 → 5.15 → 5.16
1.4 → 5.16 (T2 feiler uten PDF-mal)
6.1 → 6.2, 6.5, 6.6, 6.8
6.13 → 6.4 (dev-databasen må være ryddet før V10__vedlegg)
6.3 → 6.4 → 6.5 → 6.6
6.7 → 6.8
Å15 → 6.6
6.6 + 6.8 + 6.12 → 6.10 → 6.11
Fase 6 er ikke avhengig av fase 5 (B16).
```

---

## Logg

Kort logg over milepæler. Nyeste øverst. Én linje per hendelse, med lenke til PR der det finnes.

- **2026-12-23**: F1 [#2658](https://github.com/navikt/pensjon-etterlatte/pull/2658) (tom bucket) og F2 [#2659](https://github.com/navikt/pensjon-etterlatte/pull/2659) (ClamAV-klient) er merget til `main`. I F2 ble `Virusskanner` fjernet i review, og typene fikk nye navn (`scanResultat`, `CleanFil`, `scanFil`, `interpret`). F3 er i review. Der heter `VedleggGrenser` nå `VedleggConfig`, `skanneTimeout` heter `scanneTimeout`, og `FOR_MANGE` heter `FOR_MANGE_FILER`. GCS-URL-ene er faste konstanter, nettverksfeil blir `VedleggLagerFeil`, og ugyldige tokensvar avvises. F4 er ikke tilpasset ennå og må endres når F3 er merget.
- **2026-12-15**: PR F er delt i fire, så hver PR blir lettere å lese gjennom: F1 tom bucket (`forlenget-oms-vedlegg-bucket`), F2 ClamAV-klient (`…-clamav`), F3 filkontroll, PDF og lager (`…-filkontroll`) og F4 opplasting (`forlenget-oms-vedlegg-modul`, den eksisterende draft-PR-en). F1–F3 er laget fra `main` (`e6a9ffce`) og har ingen kode som blir kalt. Filene i F2 og F3 er like som i F4, så F4 skal kunne merge `main` uten konflikter i dem. Typene `VedleggGrenser`, `Avvisning` og `VedleggAvvist` er flyttet til `Filkontroll.kt`, fordi `PdfKonverterer` trenger dem. Review-endringene i `ClamAvKlient`, `PdfKonverterer` og `VedleggService` er tatt med, og filnavntesten er flyttet til `VedleggServiceTest`. Kjørt lokalt: `:apps:innsendt-soeknad:build` med 125 tester i F2, 133 i F3 og 147 i F4, alle grønne. ktlint er kjørt med CLI-en på de endrede Kotlin-filene. F1 er bare YAML og er ikke bygget. Ikke kontrollert: CI og deploy til dev.
- **2026-12-10**: PR F (6.3 og 6.4) laget på `forlenget-oms-vedlegg-modul` fra `main` (`5020338d`), uten commit eller PR. Vedleggskoden er hentet fra `e19e0a44`, toggle-navnet fra `b6e632b8`, og migreringen heter `V10__vedlegg.sql`. Ny i liten versjon: Unleash i `VedleggKonfig`, `iTransaksjon` og `finnKladd(…, forOppdatering)` i `SoeknadDao`, `apiModule` med egen autentisering og ny lokal kjøring (`LokalVedlegg.kt`). Ikke med: prosessering, kobling til søknaden (G), M2M og sletting etter `ARKIVERT` (H), `VedleggOppryddingJobb` og EXIF-orientering. Kjørt lokalt: `:apps:innsendt-soeknad:build` med 145 tester, 25 av dem for vedlegg, grønne. `runLokalt` er prøvd med PNG, EICAR, tekstfil, annen kilde, sletting, ClamAV nede og toggle av. Repoet har ingen `ktlintCheck`- eller `checkLicense`-task på `main`, så ktlint ble kjørt med CLI-en på de endrede filene. Ikke kontrollert: CI og deploy til dev.
- **2026-12-10**: Dokumentasjonen bor på `forlenget-oms-vedlegg` og merges ikke (B17). PR A utgår. Agenten startes fra en worktree av branchen, og kodebrancher fra `main` legges til med `/add-dir`. #2633 er lukket.
- **2026-12-10**: 6.13 utført. Utvikleren deployet `main` til dev via GitHub Actions før den manuelle ryddingen av dev-databasen til `innsendt-soeknad`. Ingen kode ble endret.
- **2026-12-10**: Vedlegg før prosessering (B16). Utvikleren vil ikke innføre prosessering og vedlegg samtidig. Vedleggene går gjennom dagens Kafka-løp, og Gjenny henter og journalfører dem. Fase 5 er parkert, og PR 0 (#2633) lukkes av utvikleren. Dokumentasjonen er samlet på `forlenget-oms-vedlegg` fra `main` med kartlegging av alle brancher og ny PR-plan. Dev-databasen må ryddes for V10–V13 (6.13). Ingen kode er endret.
- **2026-12-10**: PR 0 laget på `forlenget-oms-skjema-prosessering` fra `main`, uten PR. Migreringene har samme blob-id som på stabelen. Kjørt lokalt: `:apps:innsendt-soeknad:build` (124 tester, inkludert nye `SkjemaMigreringTest`) og `checkLicense` med `--no-configuration-cache --no-parallel`, begge grønne. `SkjemaMigreringTest` kjører V1–V13 fra tom database på postgres:18, kjører V10–V13 over en database med V1–V9 og gamle rader, prøver triggeren og grants for `cloudsqliamuser`, og kjører Kafka-løpet til `ARKIVERT`. Nytt funn: `codeql.yml` trenger `READER_TOKEN`, og selvbetjening-backend deployes også ved merge. Ikke kontrollert: CI, sjekksummene i dev-databasen og kjøring i prod.
- **2026-12-10**: Plan for PR 0: efterlatte-prosessering, CI-token, unntak i `checkLicense` og migreringene V10–V13 går til `main` uten funksjonalitet, før fase 5. Alle fire migreringene må med og være uendret, fordi Flyway ikke tillater eldre versjoner etter gcp-V12 og dev allerede har kjørt dem. Ingen kode er endret.
- **2026-12-10**: Opplasting virker i dev fra node-serveren til bucketen (bekreftet av utvikleren). Hele flyten til Gjenny er gått gjennom: Gjennys dokumentoversikt viser alle dokumentene i en journalpost, men `TilleggsinformasjonOppgaveModal` viser bare søknaden. Ny pakke 6.12 i sb. Tabell over hele flyten og kritisk vei (Å11) er lagt inn i fase 6. Ingen kode er endret.

- **2026-12-09**: Unleash-togglen for vedlegg heter `pensjon-etterlatte.innsendt-soeknad.forlenget-oms-vedlegg` og er på i development. Utvikleren valgte «forlenget» fordi vi senere skal bytte navn fra «utvidet» til «forlenget-oms», og en toggle er tungvint å endre navn på. `VedleggKonfig.kt` er oppdatert på `utvidet-oms-vedlegg-node-server`. innsendt-soeknad må deployes fra branchen etter `e56b6a19` for å treffe togglen. Resten av koden og dokumentasjonen beholder «utvidet» inntil videre.

- **2026-12-09**: 6.7 er pushet på `utvidet-oms-vedlegg-node-server` (`c0fa07af`). Utvidet-omstillingsstoenad-ui er deployet til dev fra branchen (workflow grønn, med node-servertestene). Utvikleren har logget inn i søknaden. Biome-feilene i `proxy.ts` som fantes fra før, er rettet. innsendt-soeknad i dev kjører fortsatt `3056d16f`. Opplasting er ikke prøvd.

- **2026-12-09**: 6.7 implementert lokalt på `utvidet-oms-vedlegg-node-server` (B15). Etterlatte-node-server har en egen handler for `POST /api/api/vedlegg` som strømmer multipart med TokenX, avviser med 411, 413 og 415 og sender `{ kode }` uendret videre. GET og DELETE går gjennom proxyen. Mock for vedlegg er lagt til. Node-serveren har fått sitt første testoppsett (`node:test` med ts-node, 23 tester). `yarn test` og bygg er grønne. Nais har byttet til HAProxy, så UI-appen har fått `haproxy.org/timeout-server: "120s"` i stedet for nginx-annotasjonene. Oppskrift for prøving i dev er lagt i `vedlegg.md`. Statusen er rettet: 6.5 er pushet (`0384b09e`), og 2.2 er ferdig. Stabelen er kontrollert med `git` og `gh`: alle tre brancher er like `origin`, ingen ligger bak `main`, og ingen har PR. Statusskriptet viser fortsatt bare gamle brancher.

- **2026-12-09**: 6.5 og EXIF-orientering implementert lokalt på `utvidet-oms-vedlegg-kobling`, uten commit (B14). `LAGRET`-vedlegg blir `INNSENDT` under samme lås som ferdigstillingen. Søknad med vedlegg får `PROSESSERING` uavhengig av mottakstogglen, og uten motor eller med annen søknadstype svarer innsendingen 422. Kladdsletting, konvertering og utløp markerer vedlegg på samme connection, og opplasting teller som aktivitet. `VedleggOppryddingJobb` sletter objekt og rad på leader og har metrikker. JPEG roteres etter EXIF. Tester: innsendt-soeknad 175 (11 nye), bygg, `checkLicense` og ktlint på endrede linjer. Prøvd med `runLokalt`. Statusskriptet viser bare gamle pe-brancher og får ikke Git-tilgang til søsterrepoene fra økten. Kontrollert med `git` og `gh`: fase 5-branchen og vedleggsbranchen er like `origin` og har ingen PR. `origin/utvidet-oms-send-inn` ligger igjen etter lukket [#2583](https://github.com/navikt/pensjon-etterlatte/pull/2583).

- **2026-12-09**: `main` er merget inn i fase 5-branchen (`d978f2b3`) og videre inn i vedleggsbranchen. Konflikter i veikartet og `common`-versjonen er løst. innsendt-soeknad har 164 grønne tester, og bygg og `checkLicense` er grønne. Vedleggsbranchen er deployet til dev (`3056d16f`, før merge av `main`), og bucketen finnes. Fase 5 er dermed også deployet til dev. Ingen opplasting er prøvd i dev.
- **2026-12-09**: CI-bygget av innsendt-soeknad feilet: `prosessering-core`/`-postgres` ble ikke funnet, fordi `GITHUB_TOKEN` ikke kan lese pakker fra det private repoet efterlatte-prosessering. Rettet som i Gjenny med `READER_TOKEN` i `build.gradle.kts` og backend-workflowene. Lokalt gikk det fordi pakkene lå i Gradle-cachen. Gjelder fase 5 (5.6).
- **2026-12-09**: 6.3 og 6.4 implementert lokalt på `utvidet-oms-vedlegg-innsendt-soeknad`, uten commit. Fase 6 bygger på fase 5-branchen. Patchen fra IntelliJ er delt i to commits på `utvidet-oms-mottak-prosessering`: `runLokalt` og vedleggsplanen. Planen er gjennomgått med tolv endringer (se `vedlegg.md`). B13: GCS via JSON-API, fordi google-cloud-storage stoppet `checkLicense`. Tester: innsendt-soeknad 163 (25 nye), bygg, `checkLicense` og ktlint på nye filer. Prøvd manuelt med `runLokalt`. Statusen er rettet: #2599, #2540, #2551, #2559 og #2605 er merget. Statusskriptet på `main` viser bare én gammel branch, og lib og vt er ikke kontrollert fra økten.
- **2026-12-09**: Teknisk vurdering og planforslag for vedlegg (Å4, fase 6) i [`vedlegg.md`](vedlegg.md). Kartlagt EF-løsningen fra `origin/main` (familie-ef-soknad-frontend, -soknad-api, -mottak og familie-dokument). Anbefaler egen bucket og ClamAV v2 i innsendt-soeknad framfor å gjenbruke familie-dokument. Nye åpne spørsmål Å14–Å18. Ingen kode endret.
- **2026-11-30**: Branchene i pe, sb, felles og vt er pushet med main trukket inn, uten PR. Sb #9049 og felles #642 er lukket. Rettet: Gjenny-migreringen het V364 som en ny migrering på main og er omdøpt til V365. `SoeknadSkyggeRiver` ignorerer nå kompatibilitetseventet. Lagt til lokal kjøring av mottaket (`runLokalt`) med fakes for Gjenny, dokarkiv og Kafka. Den er prøvd manuelt med alle hovedscenarioene, med ekte ey-pdfgenrs og med efterlatte-verktoys BFF. 39 trygdetid-tester i behandling feiler fortsatt på main etter #9093 og skyldes ikke denne endringen.
- **2026-11-27**: Fase 5 implementert lokalt etter B12, uten commit, push eller deployment. Lib `1.20261127092401_73059d1` er bekreftet publisert fra `main` med 5.1–5.3 (5.5). pe: task-skjema, motor, atomisk ferdigstilling med varig `mottaksflyt`, `soeknad_mottak`, T1–T4, journalføring mot dokarkiv og ey-pdfgenrs, kompatibilitetsevent for varsling, skjerming av gamle rivers og slettejobber, admin-API og dev-manifest. sb: kontekst- og overleveringsendepunkt i etterlatte-api (rolle `soeknadsmottak`) og behandling (V364). felles: ey-pdfgenrs-inbound. vt: app-registrering. Tester: innsendt-soeknad 138 (19 nye), behandling 9 nye, etterlatte-api grønn, vt typecheck/bygg/23 tester. Lokal `checkLicense` i pe feiler på moduler som også finnes i uendrede prosjekter. Sb #9049 og felles #642 er fortsatt åpne og ikke endret.
- **2026-11-27**: B12 legger mottakskjeden i innsendt-soeknad, med journalføring der og idempotent faglig håndtering i Gjenny. Fase 5 og pekere er revidert lokalt. Utvikleren vil lukke sb #9049 og felles #642, som fortsatt var åpne ved kontroll. Ingen applikasjonskode, PR-status eller deployment er endret i denne oppdateringen. Eldre logglinjer beskriver den erstattede planen.
- **2026-11-24**: Neste års inntekt er lagt til lokalt i skjema, validering, kladd og oppsummering på nb/nn/en, med visning fra 1. oktober til årsslutt. Neste års felt har egne navn og `useWatch`-variabler. Kontrakt, mottak og PDF er ikke endret; neste års svar sendes ikke inn ennå.
- **2026-11-24**: Utformingen for inntekt i inneværende år er oppdatert lokalt etter PNG-skissen, med Aksel-layout og overskrift på nb/nn/en. Ingen commit eller PR. Inntekt for neste år og datostyrt visning er ikke implementert i denne endringen.
- **2026-11-13**: Legger til `https://etterlatte.ansatt.dev.nav.no/utvidet-omstillingsstonad/soknad` i dev-manifestet. Intern ingress og ID-porten er uendret, og ekstern ingress er fortsatt deaktivert. Ingen commit eller PR.
- **2026-11-13**: Nav-32022, 5.11: sb `4fc07d911` og felles `ee186e90` er pushet og deployet til dev. Utvikleren melder at prøvesøknaden kl. 10.38 ser ut til å ha gått bra gjennom dagens mottak. Dette bekrefter ikke dokarkiv-tilgangen fra behandling (Å11). PDF-støtten er allerede merget i sb #9045 og felles #640; prod-manifestet i felles #641. PR-tekster for 5.11 er klargjort, men PR-ene er ikke opprettet. Merge vil trigge prod-deploy av Gjenny-appene og PDF-generatorene, uten å aktivere task-kjeden.
- **2026-11-13**: 5.11 implementert lokalt i sb og felles: `etterlatte-soeknad-journalfoering` deles av behandling og Kafka-appen, med lazy klienter og service i behandling. Dev-konfigurasjonen gir nettverkstilgang til dokarkiv, ey-pdfgen og ey-pdfgenrs. Eksisterende mottak og ny PDF-støtte er beholdt. Bibliotekbygg, kompilering av behandling og 16 regresjonstester i Kafka-appen samt 4 dokarkiv-tester er bestått. 5.3 er bekreftet committet og pushet, og PDF-malene finnes på lokal branch. Release-/PR-status kan ikke kontrolleres fordi GitHub-tilgangen er blokkert. Ingen commit, push eller PR for 5.11; dokarkiv-tilgang og deployment gjenstår (Å11).
- **2026-11-12**: 5.3 implementert lokalt i lib på `utvidet-oms-retry-per-type`, som bygger på 5.2: `RetryPolicy(maxAntallFeil, backoff)`, `TaskStep.retry` med motorens standard som fallback, og en test med to task-typer og ett steg uten policy i samme motor. En tidsavhengig 5.2-test (JVM-klokke mot Postgres-klokke) er rettet. `mvn verify` er grønn tre ganger på rad med JDK 25 og Testcontainers (59 tester). Statusen er kontrollert: 5.0 er merget i alle fire repoene, og #2584, #2597 og #2598 er merget i pe. Merge-status for 5.2 i lib er ikke bekreftet, fordi lib-remote gir 403. Ingen commit, push eller PR. Favro-kort for 5.3 mangler.
- **2026-11-11**: Merger main inn i `send-inn-soeknad` ([#2584](https://github.com/navikt/pensjon-etterlatte/pull/2584), NAV-31904). Beholder innsendingen og de nyere planavklaringene fra main. Oppdaterer 3.8 og aktiv branch med riktig kort og PR.
- **2026-11-10**: Nav-31931, 5.2 implementert lokalt i lib: siste feilmelding (maks 2 000 tegn fra motoren), endringstid ved alle task-oppdateringer og migreringsveiledning for vertsappene. `mvn verify` bestått i alle fire moduler med JDK 25 og Postgres i Testcontainers (52 tester). Lokal Maven 3.10 krevde eksplisitt minimal settings-fil for å unngå en oppstartsfeil. 5.1 er bekreftet merget via lib [#53](https://github.com/navikt/efterlatte-prosessering/pull/53) i lokal `main`; GitHub-oppslaget feilet på repotilgang. Ingen ny commit, push eller PR.
- **2026-11-10**: 5.1 implementert lokalt i lib på `utvidet-oms-stegtransaksjon`: offentlig `JdbcTransaksjon.connection`, `Transaksjon.jdbcConnection()` og oppdaterte docs. Tester fra en annen pakke viser commit og rollback av forretningsdata og kjeding gjennom motoren. Fem målrettede tester bestått med JDK 25 og Postgres i Testcontainers. Tilgang til alle fire repoene fungerer fra økten i `IdeaProjects`. Ingen commit, push eller PR.
- **2026-11-10**: Bekreftet at planen er merget i pe ([#2596](https://github.com/navikt/pensjon-etterlatte/pull/2596)). 5.1 er ikke startet fordi økten mangler tilgang til `efterlatte-prosessering`. Statusskriptet skiller nå Git-tilgangsfeil fra manglende branch. Endringen ligger lokalt på `utvidet-oms-status-repotilgang`, uten commit eller PR.
- **2026-11-10**: Plan for fase 5, mottak via `efterlatte-prosessering` styrt fra `efterlatte-verktoy` ([`prosessering.md`](prosessering.md), B8–B11, Å10–Å12). Statusene for 0.2, 1.3, 2.1, 2.3, 3.0, 3.2, 3.6 og 3.8 er rettet etter merget PR-er.
- **2026-11-03**: Steg 7 (3.8): «Send søknad» koblet til eksisterende kontraktmapping og API. Hindrer doble klikk under innsending, beholder svar ved feil og åpner kvitteringen før søknadsstate nullstilles. Knappetekst og feilmelding på nb/nn/en, med tester for innsending, feil, navigasjon og axe. Videreføres på `send-inn-soeknad` i [#2584](https://github.com/navikt/pensjon-etterlatte/pull/2584).
- **2026-10-27**: NAV-31515, gjennomgang av [#2558](https://github.com/navikt/pensjon-etterlatte/pull/2558): tegntellere på nb/nn/en, navigasjon fra steglisten og én felles rutedefinisjon for appen og rutetestene. Alle skjemasteg bruker stor, sentrert overskrift som i Figma. Inntektssteget bruker Aksel-komponenter og feltbredder som i eksisterende skjemaer, uten egen CSS. Felles sidestørrelse, topptekst og navigasjonsavstander er uendret. Cypress sjekker responsiv oppførsel uten faste pikselmål eller automatiske skjermbilder.
- **2026-10-26**: NAV-31515, steg 5 Inntekt (3.6), med nb/nn/en, beløpsvalidering, ReadMore og fjerning av skjulte svar. [#2558](https://github.com/navikt/pensjon-etterlatte/pull/2558).
- **2026-10-26**: Steg 4 Utdanning og tiltak (3.5, NAV-31514) implementert lokalt på `utvidet-oms-utdannelse`. Betingede felt fjernes fra kladd og kontrakt, datoer valideres før ISO-mapping, og advarsler blokkerer ikke. Aktivitetsplan vises bare ved tiltak etter stegspesifikasjonen; Å1 er fortsatt åpent. Ingen commit eller PR.
- **2026-10-22**: Steg 2 Personopplysninger (3.3) implementert lokalt på `utvidet-oms-personopplysninger`, med responsiv visning av brukeropplysninger og lenke til Folkeregisteret. PR mangler.
- **2026-10-22**: Førstesiden (3.2) er på plass på branch og oppdatert mot Figma (ingress, informasjonsseksjoner, samtykke og startknapp). Nynorsk og engelsk tekst er foreløpig KI-generert og ikke språkvasket.
- **2026-10-21**: Flytter agent, veikart, beslutninger, spesifikasjon og statusskript fra saksbehandling til `pensjon-etterlatte` mens vi bygger søknaden (B7). Oppdaterer lenker og legger igjen en peker i Gjenny. PR-er klargjøres.
- **2026-10-20** – Grunnmur (3.1) implementert lokalt på `utvidet-soknad-struktur-ny-app`: seks stegruter, RHF, fremdrift, navigasjon, kladd og kontraktmapping. Stegene er foreløpig plassholdere uten innsending. Testet mot alle tre eksempel-JSON-ene fra felles. Ingen commit eller PR ennå. Å1, Å2 og Å5 er ikke lukket.
- **2026-10-20** – Veikart, beslutninger, spesifikasjon og agenten `utvidet-oms` opprettet i saksbehandling.
- **2026-10** – PR-er åpnet for mottak: pe [#2531](https://github.com/navikt/pensjon-etterlatte/pull/2531) og sb [#8971](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/8971). Skjelett for ny app på branch i pe.
- **2026-10-09** – Kontrakt v1 merget i felles ([#620](https://github.com/navikt/pensjon-etterlatte-felles/pull/620)).
