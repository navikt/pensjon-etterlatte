# Beslutninger – forlengelse av omstillingsstønad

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
- **Beslutning:** `NySoeknadRiver` finner eller oppretter en OMS-sak og journalfører med tittelen «Søknad om forlengelse av omstillingsstønad». Deretter oppretter den en `TILLEGGSINFORMASJON`-oppgave og svarer `soeknadFordelt = false`, slik at det ikke opprettes behandling.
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
- **Beslutning:** Agenten `forlenget-oms`, veikartet, beslutningene, spesifikasjonen og statusskriptet ligger i `pensjon-etterlatte/.github/` mens vi bygger søknaden. Når arbeidet går over til behandlingsløpet i Gjenny, flyttes de samlet tilbake til `pensjon-etterlatte-saksbehandling`.
- **Hvorfor:** Agenten og dokumentasjonen skal ligge i repoet der det aktive arbeidet skjer, ikke kreve at vi starter i saksbehandling for å jobbe med søknaden.
- **Konsekvens:** Dokumentasjonsendringer går til main i `pensjon-etterlatte` via PR. Gjennys domenekontekst og agenten `gjenny-ekspert` blir i saksbehandling. Ved tilbakeflytting oppdateres hjemrepo, stier, lenker og statusskript. Status vedlikeholdes fortsatt i Favro.
- **Avklart:** 2026-10-21, etter ønske fra utvikleren

### B8 – Mottaket går gjennom prosessering i `etterlatte-behandling`
- **Beslutning:** Mottaket av forlenget OMS flyttes fra den synkrone `NySoeknadRiver` til en kjede av tasks i `etterlatte-behandling`: knytt til sak, journalfør, opprett oppgave og kvitter til innsendt-soeknad. Riveren sender bare søknaden videre når togglen `prosessering-utvidet-oms-mottak` er på. Med togglen av går B4-løpet som før.
- **Hvorfor:** Hvert steg blir idempotent, kan rekjøres og vises i `efterlatte-verktoy`, i stedet for å feile skjult i en Kafka-retry. Motoren trenger en database for outbox, og den har bare behandling. `etterlatte-behandling-kafka` har ingen.
- **Konsekvens:** Journalføringen (pdfgen og dokarkiv) må kunne kjøre fra behandling. Fase 5 i veikartet og [`prosessering.md`](prosessering.md). Gjelder dev til prod-fasen er planlagt.
- **Avklart:** 2026-11-10, utvikleren

### B9 – Steg i Gjenny skriver på stegets egen transaksjon
- **Beslutning:** `efterlatte-prosessering` gjør stegets JDBC-connection tilgjengelig for vertskode. Gjenny pakker den i en `DatabaseKontekst` og setter `Kontekst` mens steget kjører, slik at eksisterende tjenester med `inTransaction { … }` skriver på stegets transaksjon.
- **Hvorfor:** Forretningsskriv og `FULLFØRT` committer da sammen, og et retry gir ikke doble rader. Vi slipper å skrive om tjenestene.
- **Konsekvens:** Biblioteksendring først (5.1). `Kontekst` må fjernes i `finally`, ellers lekker den mellom tasks.
- **Avklart:** 2026-11-10, utvikleren

### B10 – Generisk mottak, avgjørelse per søknadstype
- **Beslutning:** Tabellen `mottatt_soeknad`, endepunktet `/api/soeknad/mottak` og task-typene `Soeknad*` er felles for alle søknadstyper. Bare steget som oppretter oppgave eller behandling (T3) skiller mellom typene. Foreløpig godtar endepunktet bare `FORLENGET_OMSTILLINGSSTOENAD`.
- **Hvorfor:** BP- og OMS-søknader kan flyttes over senere uten en ny kjede.
- **Konsekvens:** Andre søknadstyper gir `400` til de tas inn med vilje.
- **Avklart:** 2026-11-10, utvikleren

### B11 – Task-payload er bare `{ soeknadId }`
- **Beslutning:** Payload inneholder bare søknads-id. fnr og søknadsinnhold ligger i `mottatt_soeknad`. Metadata får `soeknadId`, `soeknadType`, `sakId` og `journalpostId` etter hvert som de blir kjent.
- **Hvorfor:** `UNIQUE(type, payload)` blir idempotensnøkkel per steg og søknad, og verktøyet viser ingen personopplysninger i payload.
- **Konsekvens:** Gjennys `prosessering_task` må få `UNIQUE(type, payload)` (5.6). Unntaksmeldinger i stegene skal ikke inneholde fnr, fordi de lagres som `siste_feilmelding`.
- **Avklart:** 2026-11-10, utvikleren

---

## Åpne spørsmål

### Å1 – Aktivitetsplan ved utdanning?
Figma-notatet sier at vi bare spør om aktivitetsplan ved arbeidsrettet tiltak. Eksempel-JSON-en `utvidet_omstillingsstoenad.json` i felles har likevel `aktivitetsplan` ved `UTDANNING`. **Forslag:** Bare ved tiltak. Rett eksempelet.

### Å2 – Ja/Nei eller `JaNeiVetIkke` for felles barn/tidligere gift
Figma viser Ja/Nei. Kontrakten gjenbruker `Samboer`, som har `fellesBarnEllertidligereGift: Opplysning<EnumSvar<JaNeiVetIkke>>` og et påkrevd, nullbart felt `inntekt`. **Forslag:** Gjenbruk `Samboer`, send bare `JA`/`NEI` og `inntekt = null`.

### Å3 – Hvilken sak kreves for å søke?
Figma-notatet sier at det må finnes «en sak på omstillingsstønad». Appen kaller nå `har_sak`, som i praksis dekker om bruker har eller har hatt OMS-sak. Endelig regel for hvilke opphørte saker som skal godtas, **avklares med fag**.

### Å4 – Dokumentasjon og vedlegg
Dokumentasjonssteget og dokumentasjonsseksjonen i oppsummeringen er ikke med i første versjon. Det er ikke støtte for vedlegg i kontrakten eller i innsendt-soeknad. Informasjonen om ettersending på kvitteringen beholdes. Eventuell støtte for vedlegg i søknaden må avklares for en senere versjon.

### Å5 – Utbetalingsinformasjon
Dette er ikke med i Figma. Kontrakten har `utbetalingsInformasjon` som valgfri. **Forslag:** Send `null`, siden bruker allerede har utbetaling.

### Å6 – Avvik i spørsmålstekster mellom steg og oppsummering
Oppsummeringen bruker «Hva stemmer med din situasjon i dag?», mens steg 3 bruker «Har du ny samboer eller giftet deg på nytt?». Oppsummeringen sier også «Hvor studerer du?», mens steget sier «Hvilken skole studerer du ved?». **Forslag:** Bruk samme tekst som i steget. Sjekk med innholdsdesigner.

### Å7 – `soeknadType` ved oppslag av innlogget person
`hentInnloggetPerson` sender `soeknadType=OMSTILLINGSSTOENAD`. Sjekk om innsendt-soeknad trenger `FORLENGET_OMSTILLINGSSTOENAD` her, for eksempel for adressebeskyttelse eller aldersregler.

### Å8 – Behandlingsløp i Gjenny
Teamet heller mot at søknaden skal opprette en revurdering basert på forrige behandling, men det er ikke avklart. Det er også uavklart om dette skal skje automatisk eller via oppgaven (B4), og hvilken revurderingsårsak som skal brukes. I fase 5 er det steg T3 (`SoeknadOpprettOppgave`) som byttes ut når dette er avklart.

### Å9 – Lansering
Det mangler avklaring av feature toggle, prod-nais, inngang fra nav.no eller Min side, og varsling (etterlatte-notifikasjoner).

### Å10 – Lagring og sletting av `mottatt_soeknad`
Tabellen har fnr og søknadsinnhold. Hvor lenge skal dataene ligge etter at kvitteringen (T4) er sendt? **Forslag:** Fjern `fnr` og `soeknad` når T4 er fullført, eller slett etter et fast antall dager med en jobb. Avklares med personvern.

### Å11 – Tilgang fra `etterlatte-behandling` til dokarkiv og ey-pdfgen
I dag er det `etterlatte-behandling-kafka` som journalfører. Har behandling tilgang til dokarkiv, eller må den bestilles hos teamdokumenthandtering? Nettverkstilgangen i dev er deployet i 5.11 (2026-11-13, Nav-32022), inkludert behandling i `inbound.rules` hos både ey-pdfgen og ey-pdfgenrs. Forlenget OMS bruker ey-pdfgenrs uten toggle. Prøvesøknaden går fortsatt gjennom Kafka-appen, så den bekrefter ikke at dokarkiv godtar behandlingens Azure-klient. Spørsmålet er fortsatt åpent.

### Å12 – Søknad uten eksisterende OMS-sak
Henger sammen med Å3. Skal T1 opprette en ny OMS-sak som `NySoeknadRiver` gjør i dag, eller stoppe for manuell oppfølging (`MANUELL`, arbeidspakke 5.4)?
