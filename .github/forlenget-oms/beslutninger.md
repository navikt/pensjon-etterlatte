# Beslutninger – forlenget omstillingsstønad

Logg over hvorfor ting er løst som de er. Når et åpent spørsmål (Å) er avklart, flyttes det til «Besluttet» med neste B-nummer. Skriv også hvem som avklarte det og når. Numrene gjenbrukes ikke.

Format:

```
### Bn – Kort tittel
- **Beslutning:** hva vi gjør
- **Hvorfor:** begrunnelse
- **Konsekvens:** hva dette påvirker (repo/arbeidspakke)
- **Avklart:** dato, hvem/hvor
```

---

## Besluttet

### B1 – Egen frontend-app for søknaden
- **Beslutning:** Søknaden bygges som en ny app, `apps/forlenget-omstillingsstoenad-ui` i pensjon-etterlatte. Den blir ikke en ny flyt i `omstillingsstoenad-ui`.
- **Hvorfor:** Søknaden er mye mindre enn OMS-søknaden og har andre spørsmål. En egen app gir bare det den trenger og gjør det enklere å endre uten å påvirke OMS-søknaden.
- **Konsekvens:** Noen komponenter (RHF-komponenter, inntekt og oppsummering) må kopieres fra `omstillingsstoenad-ui`, fordi det ikke finnes et delt bibliotek. Kopier bare det som trengs.
- **Avklart:** 2026-10, teamet

### B2 – Søknaden inneholder bare søker
- **Beslutning:** Kontrakten har bare `soeker` (`GjenlevendeForlengetOMS`) og innsender, ikke avdød eller barn.
- **Hvorfor:** Bruker har allerede en OMS-sak der persongalleriet er etablert.
- **Konsekvens:** Gjenny kan ikke lage persongalleri eller opplysninger fra søknaden. Behandlingen må bygge på eksisterende sak og behandling.
- **Avklart:** 2026-10, kontrakt i felles

### B3 – Advarsler blokkerer ikke innsending
- **Beslutning:** Ny samboer med felles barn eller tidligere ekteskap, giftet på nytt, studier under 50 % og verken utdanning eller tiltak gir en advarsel. Bruker kan likevel gå videre og sende inn.
- **Hvorfor:** Det er saksbehandler som avgjør retten til stønad. Vi skal informere, ikke stoppe.
- **Konsekvens:** Advarsler er ikke valideringsfeil og skal ikke hindre `Neste steg`.
- **Avklart:** 2026-10, Figma-notater

### B4 – Midlertidig mottak i Gjenny: journalføring og oppgave
- **Beslutning:** `NySoeknadRiver` finner eller oppretter en OMS-sak og journalfører med tittelen «Søknad om forlenget omstillingsstønad». Deretter oppretter den en `TILLEGGSINFORMASJON`-oppgave og svarer `soeknadFordelt = false`, slik at det ikke opprettes behandling.
- **Hvorfor:** Behandlingsløpet er ikke avklart (Å8). Vi vil kunne ta imot søknader uten å låse oss til en løsning.
- **Konsekvens:** Saksbehandler følger opp manuelt. Dette erstattes når Å8 er avklart.
- **Avklart:** 2026-10, branch `nav-31200-ta-imot-soknad-utvidet-oms`

### B5 – Veikartet ligger i saksbehandling, status ligger i Favro

Plasseringen er erstattet av B7 fra 2026-10-21. Favro er fortsatt fasit for status.

- **Beslutning:** Veikart, beslutninger, spesifikasjon og agent ligger i `pensjon-etterlatte-saksbehandling/.github/`. Favro er fasit for status, og veikartet lenker til kortene.
- **Hvorfor:** Repoet har allerede agentoppsett og domenekontekst. Status som vedlikeholdes to steder blir fort utdatert.
- **Konsekvens:** I de andre repoene laster man inn agenten med `/add-dir ../pensjon-etterlatte-saksbehandling`. Endringer i veikartet går til main via PR.
- **Avklart:** 2026-10-20

### B6 – Tekster og regler i spesifikasjonen er fasit
- **Beslutning:** `spesifikasjon.md` beskriver felt, tekster, når felt vises, validering og kontraktfelt per steg. Den oppdateres før koden når Figma endres.
- **Hvorfor:** Figma er ikke tilgjengelig for agenten, og skjermbilder sier ikke noe om validering eller kontrakt.
- **Avklart:** 2026-10-20

### B7 – Agent og dokumentasjon følger repoet vi jobber i

B18 erstatter B17: Dokumentasjonen følger arbeids-PR-ene til `main`. B12 presiserer at mottaksarbeidet i fase 5 blir i pensjon-etterlatte. En eventuell senere flytting ved arbeid på selve behandlingsløpet vurderes separat.

- **Beslutning:** Agenten `utvidet-oms`, veikartet, beslutningene, spesifikasjonen og statusskriptet ligger i `pensjon-etterlatte/.github/` mens vi bygger søknaden. Når arbeidet går over til behandlingsløpet i Gjenny, flyttes de samlet tilbake til `pensjon-etterlatte-saksbehandling`.
- **Hvorfor:** Agenten og dokumentasjonen skal ligge i repoet der det aktive arbeidet skjer, ikke kreve at vi starter i saksbehandling for å jobbe med søknaden.
- **Konsekvens:** Dokumentasjonsendringer går til main i `pensjon-etterlatte` via PR. Gjennys domenekontekst og agenten `gjenny-ekspert` blir i saksbehandling. Ved tilbakeflytting oppdateres hjemrepo, stier, lenker og statusskript. Status vedlikeholdes fortsatt i Favro.
- **Avklart:** 2026-10-21, etter ønske fra utvikleren

### B8 – Mottaket går gjennom prosessering i `etterlatte-behandling`

Erstattet av B12 den 2026-11-27. Begrunnelsen nedenfor sammenlignet bare behandling med Kafka-appen. `innsendt-soeknad` har også egen database.

- **Beslutning:** Mottaket av forlenget OMS flyttes fra den synkrone `NySoeknadRiver` til en kjede av tasks i `etterlatte-behandling`: knytt til sak, journalfør, opprett oppgave og kvitter til innsendt-soeknad. Riveren sender bare søknaden videre når togglen `prosessering-utvidet-oms-mottak` er på. Med togglen av går B4-løpet som før.
- **Hvorfor:** Hvert steg blir idempotent, kan rekjøres og vises i `efterlatte-verktoy`, i stedet for å feile skjult i en Kafka-retry. Motoren trenger en database for outbox, og den har bare behandling. `etterlatte-behandling-kafka` har ingen.
- **Konsekvens:** Journalføringen (pdfgen og dokarkiv) må kunne kjøre fra behandling. Fase 5 i veikartet og [`prosessering.md`](prosessering.md). Gjelder dev til prod-fasen er planlagt.
- **Avklart:** 2026-11-10, utvikleren

### B9 – Steg i Gjenny skriver på stegets egen transaksjon

Gjenny-koblingen erstattes av B12 for søknadsmottaket. Prinsippet om samme transaksjon for lokale data og task-status gjelder fortsatt. Biblioteksstøtten fra 5.1 beholdes.

- **Beslutning:** `efterlatte-prosessering` gjør stegets JDBC-connection tilgjengelig for vertskode. Gjenny pakker den i en `DatabaseKontekst` og setter `Kontekst` mens steget kjører, slik at eksisterende tjenester med `inTransaction { … }` skriver på stegets transaksjon.
- **Hvorfor:** Forretningsskriv og `FULLFØRT` committer da sammen, og et retry gir ikke doble rader. Vi slipper å skrive om tjenestene.
- **Konsekvens:** Biblioteksendring først (5.1). `Kontekst` må fjernes i `finally`, ellers lekker den mellom tasks.
- **Avklart:** 2026-11-10, utvikleren

### B10 – Generisk mottak, avgjørelse per søknadstype

Plasseringen av mottaksdata og API erstattes av B12. Avgrensningen til forlenget OMS beholdes. BP og vanlig OMS flyttes ikke nå.

- **Beslutning:** Tabellen `mottatt_soeknad`, endepunktet `/api/soeknad/mottak` og task-typene `Soeknad*` er felles for alle søknadstyper. Bare steget som oppretter oppgave eller behandling (T3) skiller mellom typene. Foreløpig godtar endepunktet bare `FORLENGET_OMSTILLINGSSTOENAD`.
- **Hvorfor:** BP- og OMS-søknader kan flyttes over senere uten en ny kjede.
- **Konsekvens:** Andre søknadstyper gir `400` til de tas inn med vilje.
- **Avklart:** 2026-11-10, utvikleren

### B11 – Task-payload er bare `{ soeknadId }`

Payload-regelen beholdes i B12. Søknadsinnholdet blir i `innsendt-soeknad`, ikke i en ny `mottatt_soeknad` i Gjenny.

- **Beslutning:** Payload inneholder bare søknads-id. fnr og søknadsinnhold ligger i `mottatt_soeknad`. Metadata får `soeknadId`, `soeknadType`, `sakId` og `journalpostId` etter hvert som de blir kjent.
- **Hvorfor:** `UNIQUE(type, payload)` blir idempotensnøkkel per steg og søknad, og verktøyet viser ingen personopplysninger i payload.
- **Konsekvens:** Gjennys `prosessering_task` må få `UNIQUE(type, payload)` (5.6). Unntaksmeldinger i stegene skal ikke inneholde fnr, fordi de lagres som `siste_feilmelding`.
- **Avklart:** 2026-11-10, utvikleren

### B12 – Innsendt-soeknad eier mottakskjeden
- **Utsatt 2026-12-10 (B16):** Gjelder fortsatt som plan for fase 5, men fase 5 er parkert til vedleggene er i prod.
- **Beslutning:** `innsendt-soeknad` bruker `efterlatte-prosessering` i sin egen Postgres. Appen lagrer søknaden og første task atomisk, henter journalføringskontekst fra Gjenny, genererer PDF, journalfører og overleverer den journalførte søknaden til Gjenny. Mottaket fullføres lokalt etter bekreftet overlevering. Det trengs ingen Kafka-kvittering tilbake til samme app.
- **Hvorfor:** Søknaden og mottaksstatusen finnes allerede her. Vi unngår en ny kopi av søknadsinnholdet i behandling og en ekstra kvitteringsflyt. Databasekravet i B8 utelukker ikke innsendt-soeknad.
- **Ansvar i Gjenny:** Gjenny avgjør sakstilknytning, eventuell opprettelse av sak, oppgave og behandling. Inntil Å8 er avklart, oppretter Gjenny en `TILLEGGSINFORMASJON`-oppgave som i B4. Innsendt-soeknad skal ikke velge revurderingsårsak eller tolke pågående behandlinger.
- **Garantier:** Valget mellom gammel og ny flyt lagres per søknad. Task-payload er bare `{ soeknadId }`. Lokale data, neste task og `FULLFØRT` bruker samme connection. Gjenny dedupliserer overlevering atomisk på en stabil søknadsnøkkel og returnerer samme resultat ved retry. Eksterne kall har minst-én-gang-semantikk.
- **Konsekvens:** Fase 5 og `prosessering.md` revideres. `mottatt_soeknad`, `StegKontekst`, journalføringsklienter og mottaksruting i behandling fra den gamle planen utgår. Eksisterende prosessering i behandling beholdes for andre formål. Driftsflaten får innsendt-soeknad som egen datakilde via API og OBO, aldri direkte databasekobling.
- **Avgrensning:** Først forlenget OMS i dev. B4 er referanse for atferd. Å3, Å8, Å9 og Å12 er fortsatt åpne. Ingen automatisk overgang til gammelt løp ved feil i en task.
- **PR-er:** Utvikleren vil lukke felles [#642](https://github.com/navikt/pensjon-etterlatte-felles/pull/642) og sb [#9049](https://github.com/navikt/pensjon-etterlatte-saksbehandling/pull/9049). De erstattes av nye endringer for riktig app. Begge er lukket av utvikleren (kontrollert 2026-11-30). Ingen PR er lukket, endret eller merget av agenten.
- **Status:** Implementert lokalt i alle berørte repoer 2026-11-27, uten commit eller deployment. Detaljer og avvik fra planen står under «Implementasjonsstatus» i [`prosessering.md`](prosessering.md).
- **Avklart:** 2026-11-27, utvikleren i arkitektursamtalen. Det lokale Å13-notatet er innarbeidet her og i den tekniske planen.

### B13 – Vedlegg lagres via GCS JSON-API, ikke google-cloud-storage
- **Beslutning:** Innsendt-soeknad snakker med bucketen gjennom en liten Ktor-klient mot GCS JSON-API-et. Token hentes fra metadataserveren (workload identity). Opplasting bruker `ifGenerationMatch=0`, så et objekt aldri blir overskrevet.
- **Hvorfor:** google-cloud-storage drar inn opentelemetry-sdk, opencensus, grpc og mer. `checkLicense`, som CI kjører, feilet på 30 moduler, også moduler vi hadde fra før. Uten biblioteket går den grønt. Appen bruker allerede Ktor-klienter.
- **Konsekvens:** Gjelder fase 6 ([`vedlegg.md`](vedlegg.md)). Tester og `runLokalt` bruker en lager i minnet i stedet for `LocalStorageHelper`. Det gjenstår å verifisere i dev at podden når `storage.googleapis.com` og metadataserveren.
- **Avklart:** 2026-12-09, utvikleren

### B14 – Vedlegg følger kladden og krever prosesseringsløpet
- **Erstattet 2026-12-10 av B16.** Kravet om prosessering gjelder ikke lenger. Låsing ved innsending og sletting ved kladdsletting og utløp gjelder fortsatt.
- **Beslutning:** Tabellen er fasit. Ved innsending blir alle `LAGRET`-vedlegg på kladden `INNSENDT`, i samme transaksjon og under samme `FOR UPDATE` som ferdigstillingen. En søknad med vedlegg får mottaksflyt `PROSESSERING` når motoren er aktivert, uavhengig av mottakstogglen. Er motoren av, avvises søknaden tydelig, og ingenting lagres. Andre søknadstyper enn forlenget OMS med vedlegg avvises inntil videre. Innsendte vedlegg slettes aldri før mottaket er fullført.
- **Hvorfor:** Bruker skal ikke bli stående fast på siste steg fordi togglen er av, og vedlegg skal aldri forkastes uten at bruker får beskjed. Kafka-løpet kan ikke journalføre vedlegg.
- **Konsekvens:** `POST /api/soeknad` svarer 422 med `kode` `VEDLEGG_MOTTAK_AV` eller `VEDLEGG_IKKE_STOETTET` (statuskoden og kodene er valgt av agenten). Avvisningen gjelder også innsending der innsender ikke er søker, fordi kladden da ville blitt konvertert (BP). Kladdsletting, konvertering og utløp markerer vedleggene `SKAL_SLETTES` på samme connection, og `VedleggOppryddingJobb` sletter dem. T4 markerer innsendte vedlegg i 6.6. UI må vise feilen når 6.8 bygges.
- **Status:** Committet og pushet 2026-12-09 på pe `utvidet-oms-vedlegg-kobling` (`0384b09e`, 6.5), ikke deployet. Se [`vedlegg.md`](vedlegg.md).
- **Avklart:** 2026-12-09, utvikleren i oppgaven for 6.5

### B15 – Opplasting strømmes gjennom node-serveren, og ingressen styres med HAProxy-annotasjoner
- **Beslutning:** Etterlatte-node-server har en egen handler for `POST /api/api/vedlegg`. Den strømmer multipart-requesten uendret til innsendt-soeknad med TokenX og bare nødvendige headere. Den avviser over grensen (10 MiB + 64 KiB, som i innsendt-soeknad) med 413 og `FOR_STOR` før noe sendes videre. UI-appen får `haproxy.org/timeout-server: "120s"`. Node-serveren testes med `node:test` og ts-node, uten nye avhengigheter.
- **Hvorfor:** Den generelle proxyen sender bare JSON, og `parser.json()` har en grense på 100 kB. Nais byttet fra nginx til HAProxy i mai 2026, og `nginx.ingress.kubernetes.io/*` har ingen effekt lenger. Standard `timeout-server` er 60 s, men skanningen kan ta 95 s. Node-serveren hadde ingen tester. ts-node fulgte allerede med ts-node-dev, så vi slapp endringer i `yarn.lock`.
- **Konsekvens:** Handleren finnes i alle UI-appene. Mot backends uten vedleggsrute svarer den 404. Grensen må holdes lik `VedleggGrenser.maksBytesPerFil` + `MULTIPART_MARGIN` i innsendt-soeknad. Body-grense i HAProxy og Wonderwall må bekreftes i dev.
- **Status:** Pushet 2026-12-09 på pe `utvidet-oms-vedlegg-node-server` (`c0fa07af`, 6.7), og UI-appen er deployet til dev. Se [`vedlegg.md`](vedlegg.md).
- **Avklart:** 2026-12-09, utvikleren (HAProxy i stedet for nginx, `node:test` og mock for vedlegg)

### B16 – Vedlegg før prosessering, og Gjenny journalfører vedleggene
- **Beslutning:** Vedlegg (fase 6) går i prod før prosessering (fase 5), og de to løpene blandes ikke. Søknaden med vedlegg går gjennom dagens Kafka-løp. `soeknad_innsendt` har bare referanser til vedleggene (`VedleggReferanse`). `NySoeknadRiver` i etterlatte-behandling-kafka henter PDF-ene fra innsendt-soeknad med maskintoken (Azure) og legger dem i samme journalpost som søknaden. Innsendt-soeknad markerer vedleggene for sletting når `JournalpostSkrevet` setter `ARKIVERT`.
- **Hvorfor:** Utvikleren mener det blir for stor endring å innføre prosessering og vedlegg samtidig. Vedleggene er det brukeren trenger først. Kafka-løpet journalfører allerede søknaden og har retry (ny publisering etter 45 minutter) og idempotens (`eksternReferanseId`). Innsendt-soeknad trenger da ikke tilgang til dokarkiv, så Å11 blokkerer ikke vedleggene.
- **Alternativer som ble vurdert:** Innsendt-soeknad journalfører selv (krever Å11 og et nytt løp), og vedleggene sendes på Kafka (for store meldinger, og filene havner i flere systemer).
- **Konsekvens:** Fase 5 og PR 0 (#2633) parkeres. Vedleggsmodulen bygges fra `main` med egen migrering (`V10__vedlegg.sql`), uten mottaksflyt og uten efterlatte-prosessering. Dev-databasen må ryddes for V10–V13 fra stabelen (6.13). Innsendt-soeknad får et M2M-endepunkt bare for `etterlatte-behandling-kafka`, med Nais-tilgang begge veier. Togglen for vedlegg må ikke slås på i et miljø før behandling-kafka med støtte for vedlegg er deployet der. Når fase 5 tas opp igjen, må T2 lese vedleggene fra bucketen selv eller beholde hentingen i Gjenny. Det avgjøres da.
- **Status:** Bare dokumentert, på pe `forlenget-oms-vedlegg`. Ingen kode er endret.
- **Avklart:** 2026-12-10, utvikleren (vedlegg først, Gjenny henter, lukker #2633)

### B17 – Dokumentasjonen på egen branch (erstattet av B18)
- **Beslutning:** Agenten, veikartet, beslutningene, spesifikasjonen og de tekniske planene vedlikeholdes på pe-branchen `forlenget-oms-vedlegg`. Branchen holdes i live og merges ikke til `main`. Agenten startes alltid fra en worktree av denne branchen. Kodebrancher lages fra `main` i egne worktrees og legges til med `/add-dir`.
- **Hvorfor:** Utvikleren vil ikke ha dokumentasjons-PR-er til `main` for hver endring i planen.
- **Konsekvens:** Erstatter delen av B7 som sier at dokumentasjonen går til `main` via PR. Dokumentasjonen på `main` er fra før B16 og er utdatert. Kode-PR-er skal ikke ha med dokumentasjonen. PR A i PR-planen utgår. Hvis en agent startes fra `main` eller en kodebranch, leser den den gamle planen.
- **Avklart:** 2026-12-10, utvikleren

### B18 – Dokumentasjonen følger arbeids-PR-ene
- **Beslutning:** `.github/forlenget-oms/` i `pensjon-etterlatte` er kilden til gjeldende roadmap, beslutninger, spesifikasjon og tekniske planer. Dokumentasjonen følger arbeidsbranchene og merges med arbeids-PR-ene. Vi holder dokumentasjonen adskilt fra kodeendringene i PR B (6.7).
- **Hvorfor:** Neste arbeidsbranch skal få gjeldende plan fra `main`, uten en egen dokumentasjonsbranch å holde oppdatert.
- **Konsekvens:** Slett `forlenget-oms-vedlegg` først når PR B er merget og dokumentasjonen er på `main`. Parallelle PR-er oppdaterer bare sitt eget steg og tar inn nyere roadmap-endringer fra `main` før merge. Søsterrepoene lenker til roadmapet i stedet for å kopiere det.
- **Avklart:** 2026-12-23, utvikleren

---

## Åpne spørsmål

### Å1 – Aktivitetsplan ved utdanning?
Figma-notatet sier at vi bare spør om aktivitetsplan ved arbeidsrettet tiltak. Eksempel-JSON-en `utvidet_omstillingsstoenad.json` i felles har likevel `aktivitetsplan` ved `UTDANNING`. **Forslag:** Bare ved tiltak. Rett eksempelet.

### Å2 – Ja/Nei eller `JaNeiVetIkke` for felles barn/tidligere gift
Figma viser Ja/Nei. Kontrakten gjenbruker `Samboer`, som har `fellesBarnEllertidligereGift: Opplysning<EnumSvar<JaNeiVetIkke>>` og et påkrevd, nullbart felt `inntekt`. **Forslag:** Gjenbruk `Samboer`, send bare `JA`/`NEI` og `inntekt = null`.

### Å3 – Hvilken sak kreves for å søke?
Figma-notatet sier at det må finnes «en sak på omstillingsstønad». Appen kaller nå `har_sak`, som i praksis dekker om bruker har eller har hatt OMS-sak. Endelig regel for hvilke opphørte saker som skal godtas, **avklares med fag**.

### Å4 – Dokumentasjon og vedlegg
Steg 6 er ikke kartlagt. Det er ikke støtte for vedlegg i kontrakten eller i innsendt-soeknad. Oppsummeringen i Figma viser «Studieplan.pdf». **Foreløpig:** tom side.

Teknisk forslag 2026-12-09 i [`vedlegg.md`](vedlegg.md): egen bucket og ClamAV v2 i innsendt-soeknad, ett dokument per vedlegg i journalposten og sletting når søknaden er journalført. Journalføringen skjer i Gjenny (B16). Ikke besluttet. Faglige og sikkerhetsmessige avklaringer står i Å14–Å18.

Planen ble gjennomgått mot koden 2026-12-09 med tolv endringer (se «Endret etter gjennomgang» i `vedlegg.md`). 6.3 og 6.4 er bygd lokalt med midlertidige valg for Å14–Å18, som er lette å endre.

6.5 er committet og pushet 2026-12-09 etter B14, sammen med EXIF-orientering for mobilbilder. 6.7 (node-server) er implementert lokalt (B15). Å14–Å18 er fortsatt åpne.

### Å5 – Utbetalingsinformasjon
Dette er ikke med i Figma. Kontrakten har `utbetalingsInformasjon` som valgfri. **Forslag:** Send `null`, siden bruker allerede har utbetaling.

### Å6 – Avvik i spørsmålstekster mellom steg og oppsummering
Oppsummeringen bruker «Hva stemmer med din situasjon i dag?», mens steg 3 bruker «Har du ny samboer eller giftet deg på nytt?». Oppsummeringen sier også «Hvor studerer du?», mens steget sier «Hvilken skole studerer du ved?». **Forslag:** Bruk samme tekst som i steget. Sjekk med innholdsdesigner.

### Å7 – `soeknadType` ved oppslag av innlogget person
`hentInnloggetPerson` sender `soeknadType=OMSTILLINGSSTOENAD`. Sjekk om innsendt-soeknad trenger `FORLENGET_OMSTILLINGSSTOENAD` her, for eksempel for adressebeskyttelse eller aldersregler.

### Å8 – Behandlingsløp i Gjenny
Teamet heller mot at søknaden skal opprette en revurdering basert på forrige behandling, men det er ikke avklart. Det er også uavklart om dette skal skje automatisk eller via oppgaven (B4), og hvilken revurderingsårsak som skal brukes. Etter B12 ligger avgjørelsen i Gjennys håndtering av den journalførte søknaden. Innsendt-soeknad beholder overleveringssteget.

### Å9 – Lansering
Det mangler avklaring av feature toggle, prod-nais, inngang fra nav.no eller Min side, og varsling (etterlatte-notifikasjoner).

Kartlagt 2026-11-27: I dag sender etterlatte-notifikasjoner en Min side-beskjed med SMS («Vi har mottatt søknaden din om forlenget omstillingsstønad») når `soeknad_innsendt` med `@dokarkivRetur` kommer tilbake fra Gjenny, også ved ukjent bruker. Prosesseringsløpet publiserer et kompatibilitetsevent som gir samme beskjed. **Må avklares før aktivering:** Skal denne beskjeden videreføres for forlenget OMS? Toggle for nye søknader er lagt i Unleash (`pensjon-etterlatte.innsendt-soeknad.utvidet-oms-mottak-prosessering`) og er av.

### Å10 – Lagring og sletting av mottaksdata
B12 fjerner behovet for `mottatt_soeknad` i behandling. Innsendt-soeknad har allerede en jobb som sletter `innhold` etter `ARKIVERT` eller `BEHANDLINGLAGRET`. Ny flyt må ikke sette en slik status før overleveringen til Gjenny er bekreftet og nødvendige integrasjonshendelser er varig sikret. Avklar levetid for journalføringskontekst, journalpostreferanser, tasks, metadata og operatørlogg. Eksisterende slettejobb løser ikke alle nye sletteregler.

Implementert 2026-11-27: `ARKIVERT` settes først i siste task, og innholdet slettes da av dagens jobb. Søknader i prosesseringsløpet unntas fra slettingen av utgåtte kladder, så et stoppet mottak beholder innholdet til det er fulgt opp. `soeknad_mottak` (interne referanser, ikke fnr), tasks og operatørlogg slettes ikke. Operatørloggen kan inneholde stacktracer. **Må avklares:** levetid for disse radene, og hva som skal skje med innholdet når en operatør avbryter et mottak.

### Å11 – Tilgang fra `innsendt-soeknad` til dokarkiv og PDF-generator
**Parkert med fase 5 (B16).** Blokkerer ikke vedleggene, fordi Gjenny journalfører.

Innsendt-soeknad trenger etter B12 nettverkstilgang og egen godkjent Azure-klient mot dokarkiv, samt tilgang til ey-pdfgenrs for forlenget OMS. Dev-tilgangen som tidligere ble deployet for behandling, tester ikke denne klienten. Bekreft tilgangen fra innsendt-soeknad etter deployment. Gi ikke tilgang til gammel PDF-generator uten at den nye flyten faktisk trenger den.

Status 2026-11-27: innsendt-soeknad har outbound mot `dokarkiv-q2.dev-fss-pub.nais.io` og `ey-pdfgenrs` i lokalt dev-manifest, og ey-pdfgenrs har inbound på lokal felles-branch. **Ekstern blokkering:** teamdokumenthandtering må pre-autorisere `dev-gcp:etterlatte:innsendt-soeknad` for dokarkiv. Uten det stopper T2 med `DokarkivFeil: Dokarkiv svarte 401/403`.

### Å12 – Søknad uten eksisterende OMS-sak
Henger sammen med Å3. Skal Gjenny opprette en ny OMS-sak som `NySoeknadRiver` gjør i dag, eller stoppe for manuell oppfølging? B12 avgjør ikke dette. Behold dagens oppførsel inntil fag avklarer noe annet. Biblioteksstøtte for `MANUELL` (5.4) er valgfri.

### Å13 – Plassering av mottakskjeden (avklart)
Avklart som B12 den 2026-11-27. Nummeret beholdes for historikk og gjenbrukes ikke.

### Å14 – Hvilke dokumenter, og må bruker laste opp?
Hvilke dokumenttyper trengs for utdanning og tiltak? Er vedlegg påkrevd, eller kan bruker velge «sender senere» eller «har sendt før»? Hvordan ettersender bruker dokumentasjon? **Avklares med fag.** Styrer kontrakten (6.1) og steg 6 (6.8). Se [`vedlegg.md`](vedlegg.md).

**Midlertidig (2026-12-09):** lokal enum `Dokumenttype` i innsendt-soeknad med `UTDANNING`, `ARBEIDSRETTET_TILTAK` og `ANNET`. Vedlegg er valgfritt.

**Midlertidig for 6.8 (2026-12-09, utvikleren):** vedlegg er valgfritt med en advarsel som ikke blokkerer, og dokumenttypen settes ut fra svaret i steg 4. Se steg 6 i `spesifikasjon.md`.

**Forslag til spørsmål til fag (2026-12-09).** Svarene avgjør kontrakten (6.1) og steg 6 (6.8), og skal skrives inn i `spesifikasjon.md` før 6.8 starter (B6).

1. **Hva må dokumenteres?** Introsiden krever studiested, studie, omfang og periode ved utdanning, og at det tydelig går fram hvem dokumentasjonen gjelder. Hva trengs ved arbeidsrettet tiltak? Har Nav det allerede når bruker har aktivitetsplan?
2. **Påkrevd eller valgfritt?** Må bruker laste opp noe for å sende inn? Hvis ikke: skal bruker svare «sender senere» eller «har sendt før», eller er det nok at feltet er tomt? Skal vi vise en advarsel som ikke blokkerer (B3)?
3. **Ettersending:** Hvordan sender bruker dokumentasjon etter innsending? Via ettersending på nav.no (hvilket skjemanummer?), eller ved at saksbehandler ber om det? Finnes det en frist, og hva skjer hvis den går ut?
4. **Dokumenttyper:** Holder én type per aktivitet («Dokumentasjon av utdanning», «Dokumentasjon av arbeidsrettet tiltak»)? Da settes typen automatisk ut fra steg 4, og bruker slipper å velge. Trenger vi «Annet»?
5. **Ingen av disse:** Skal steg 6 vises når bruker har svart «Ingen av disse gjelder for meg» i steg 4?
6. **Hva skal vi ikke ha?** Hvilke opplysninger skal bruker ikke sende, for eksempel helseopplysninger (PVK)? Teksten i steget bør si det.
7. **Titler i journalposten:** Er titlene ovenfor riktige for saksbehandler i Gjenny? Brevkode og kategori avklares med arkiv (Å15).
8. **Grenser (Å17):** Holder 10 filer, 10 MB per fil og 30 MB totalt? Er 50 sider per PDF nok?

Spørsmål til innholdsdesign: tittel, ingress og hjelpetekst for steget, tekster for filkrav, feilmeldinger for hver avvisningskode (`FILTYPE`, `FOR_STOR`, `FOR_MANGE`, `FOR_MANGE_SIDER`, `KRYPTERT_PDF`, `UGYLDIG_FIL` og `VIRUS`, pluss 503 og 409) og for `VEDLEGG_MOTTAK_AV` ved innsending, og hvordan seksjonen «Dokumenter» ser ut i oppsummeringen. Figma viser filnavnet («Studieplan.pdf»).

### Å15 – Arkivering av vedlegg
Hvilken brevkode og dokumentkategori skal søknaden og vedleggene ha? I dag er `brevkode="XX.YY-ZZ"` hardkodet i innsendt-soeknad. Godtar dokarkiv PDF i `ARKIV`-varianten, eller kreves PDF/A? Hvor stor kan én request til dokarkiv være? **Avklares med fag og teamdokumenthandtering.**

### Å16 – Kryptering i appen og myk sletting i bucketen
GCS krypterer i hvile, men teammedlemmer med tilgang til GCP-prosjektet kan lese objektene. **Forslag:** AES-256-GCM i appen med tilfeldig nonce per objekt og nøkkel i Nais-secret. Sjekk også hvilken soft delete-policy Nais setter på buckets. Avgjøres i ROS-en.

**Kontrollert 2026-12-09:** Nais-spec har ikke felt for myk sletting, så GCS-standarden på 7 dager gjelder. Slettede vedlegg kan altså gjenopprettes i 7 dager. **Midlertidig:** ingen kryptering i appen. `noekkel_id` er tom, og lagringen ligger bak `VedleggLager`, så kryptering kan legges til senere.

### Å17 – Grenser for vedlegg
**Forslag:** 10 MB per fil, 10 filer og 30 MB totalt per søknad, 50 sider per PDF. Totalgrensen må passe med grensen i dokarkiv (Å15).

**Midlertidig (2026-12-09, `VedleggGrenser`):** som forslaget, pluss 40 megapiksler per bilde, 30 opplastinger per kladd (også slettede), 2 samtidige filer per pod og ClamAV-timeout på 95 sekunder.

Node-serveren har samme grense per fil (`MAKS_OPPLASTING_BYTES`, B15). Endres grensen, må begge endres.

### Å18 – Vedlegg når journalføringen har stoppet
Innsendte vedlegg slettes ikke før de er journalført. Bucketens livssyklusregel (forslag: 30 dager) sletter likevel alle objekter etter en tid. Hvor lenge kan journalføringen i Gjenny stå, og hvilken alarm trengs? Etter B16 publiseres søknaden på nytt hvert 45. minutt til den er journalført.

**Mulig løsning:** Nais støtter `lifecycleCondition.daysSinceCustomTime`. Kladdvedlegg kan få kort levetid, og ved innsending kan `customTime` flyttes fram, slik at innsendte vedlegg ikke slettes av regelen. **Midlertidig:** `age: 30`.
