# Spesifikasjon – søknad om utvidet omstillingsstønad

Fasit for hvordan søknaden skal oppføre seg (B6). Spesifikasjonen er skrevet ut fra Figma og notatene fra design.

- **Figma:** [Utvidet omstillingsstønad (forlengelse)](https://www.figma.com/design/mnsytPN6FESmWDi2kP2CqI/Utvidet-omstillingst%C3%B8nad--forlengelse-?node-id=292-11804)
- **Kontrakt:** `UtvidetOmstillingsstoenad` i `pensjon-etterlatte-felles/common/.../innsendtsoeknad/utvidetomstillingsstoenad/`
- **Eksempler:** `common/src/test/resources/soeknad/utvidet_omstillingsstoenad*.json` i felles

Når Figma endres, oppdateres denne filen først, deretter koden. Avvik og uavklarte punkter står i [beslutninger.md](beslutninger.md) og er merket med Å-nummer her.

## Felles regler

- **Layout:** Overskriften «Pengestøtte / Søknad om utvidet omstillingsstønad» med ikon, og språkvelger (nb/nn/en).
- **Fremdrift:** Fremdriftslinje, «Steg x av y» og «Vis alle steg». Steg 2–6 og oppsummeringen telles med. Introsiden og kvitteringen telles ikke med. Figma viser «Steg 4 av 4» på oppsummeringen, så tellingen må bekreftes med design.
- **Navigasjon:** `Forrige steg`, `Neste steg` og `Avbryt`. `Neste steg` validerer steget. Ved feil vises Aksel `ErrorSummary` øverst, med fokus og lenker til feltene.
- **Advarsler** (`Alert variant="warning"`) blokkerer aldri (B3).
- **Lagring:** Kladden lagres ved hvert stegbytte. Den slettes etter 72 timer uten aktivitet, slik det står på introsiden.
- **Avbryt:** Gir valget mellom å fortsette senere og å slette søknaden, som i de andre søknadene.
- **Tekster:** Alle tekster ligger i `locales/{nb,nn,en}.ts`. Kontrakten får spørsmålsteksten (`spoersmaal`) og svarteksten (`innhold`) på språket bruker har valgt.
- **Felt som skjules:** Når et betinget felt skjules, skal verdien fjernes fra state og ikke sendes med (`shouldUnregister` eller eksplisitt nullstilling).
- **Fødselsnummer:** Valideres med `@navikt/fnrvalidator` og godtar også d-nummer.
- **Beløp:** Bare heltall ≥ 0. Mellomrom er tillatt i input, men fjernes før innsending (som `RHFInntektInput` i `omstillingsstoenad-ui`).

---

## Steg 1 – Introside

**Forutsetning:** Bruker må ha eller ha hatt en sak på omstillingsstønad (Å3). Dette sjekkes med `GET /api/api/sak/oms/har_sak`.

### Variant A – har sak
- **Veilederboble:** «Hei, {fornavn}!» med teksten om at stønaden sikrer inntekt i inntil 3 år etter dødsfallet og kan forlenges med inntil 2 år ved utdanning eller tiltak. Periodene må henge sammen. Boblen lenker til «om omstillingsstønad» i ny fane.
- **Her kan du søke om:** Søknaden gjelder forlengelse for bruker som skal ta utdanning eller delta i arbeidsrettet tiltak. Bruker må allerede ha omstillingsstønad. Teksten lenker til søknad om omstillingsstønad.
- **Før du søker:** Ved utdanning må bruker dokumentere navn på studiested, navn på studie, hvor mye hen skal studere og perioden. Dokumentasjonen må vise tydelig hvem den gjelder.
- **Accordions:** Informasjonen vi henter om deg · Hvordan vi behandler personopplysninger · Automatisk saksbehandling · Vi lagrer svar underveis. Fullstendig tekst står i Figma.
- **Lenke:** «Les mer om viktigheten av å gi riktige opplysninger»
- **Samtykke** (checkbox): «Jeg vil svare så godt jeg kan på spørsmålene i søknaden.» Feltet er **påkrevd** for å starte. Kontrakt: `harSamtykket`.
- **Knapp:** `Start søknad`

### Variant B – har ikke sak
- **Advarsel:** «Du har ikke omstillingsstønad» – «Du må ha omstillingsstønad fra før av for å kunne søke om utvidet stønad.»
- **Om omstillingsstønad:** Kort tekst og to lenkepaneler: «Les mer om omstillingsstønad» og «Søk om omstillingsstønad».
- Det finnes ingen startknapp.

**Feil i sjekken av sak:** Vis `SystemUtilgjengelig`. Ikke slipp bruker videre.

> `locales/nb.ts` på branchen har fortsatt forsidetekster fra OMS-søknaden. De må byttes ut.

---

## Steg 2 – Personopplysninger

Bare visning, ingen inndata. Hentes fra `BrukerContext` (`/api/person/innlogget`, se Å7).

| Felt | Kilde |
|------|-------|
| Navn, Fødselsnummer, Bostedsadresse, Sivilstatus, Statsborgerskap, Telefonnummer | Innlogget person (PDL/KRR) |

- **Info-alert:** «Er opplysningene feil?» – «Hvis opplysningene vi har om deg er feil, må du endre disse i Folkeregisteret.» Lenken «Endre opplysningene i Folkeregisteret» åpnes i ny fane.
- **Kontrakt:** `innsender` og `soeker` (`GjenlevendeUtvidetOMS`: fornavn, etternavn, foedselsnummer)

---

## Steg 3 – Situasjonen din i dag

Vi spør fordi ny samboer eller nytt ekteskap kan påvirke retten til stønad.

| Felt | Type | Vises når | Validering | Kontrakt |
|------|------|-----------|------------|----------|
| Har du ny samboer eller giftet deg på nytt? | Radio: Jeg har ny samboer / Jeg har giftet meg på nytt / Ingen av delene | Alltid | Påkrevd | `situasjonenDinIDag.nySivilstand.svar` → `NY_SAMBOER` / `GIFTET_PAA_NYTT` / `INGEN_AV_DELENE` |
| Samboers fornavn | Tekst | Ny samboer | Påkrevd | `nySivilstand.opplysning.fornavn` |
| Samboers etternavn | Tekst | Ny samboer | Påkrevd | `nySivilstand.opplysning.etternavn` |
| Samboers fødselsnummer | Tekst | Ny samboer | Påkrevd, gyldig fnr/d-nr, ikke eget fnr | `nySivilstand.opplysning.foedselsnummer` |
| Har eller har dere hatt felles barn, eller har dere tidligere vært gift? | Radio: Ja / Nei (Å2) | Ny samboer | Påkrevd | `nySivilstand.opplysning.fellesBarnEllertidligereGift` |

`Samboer.inntekt` sendes som `null` (Å2).

**InfoCard** (`data-color="warning"`, blokkerer ikke):
- Felles barn eller tidligere gift = Ja: «Ikke rett til omstillingsstønad» – «Du har ikke rett til omstillingsstønad hvis du er samboer med en person du har eller har hatt felles barn med, eller med en person du tidligere har vært gift med.»
- Giftet på nytt: «Ikke rett til omstillingsstønad» – «Du har ikke rett til omstillingsstønad når du har giftet deg på nytt.»

---

## Steg 4 – Utdannelse og tiltak

For å få utvidet stønad må bruker studere eller delta i arbeidsrettet tiltak.

| Felt | Type | Vises når | Validering | Kontrakt |
|------|------|-----------|------------|----------|
| Hva gjelder for deg? | Radio: Jeg tar eller skal ta utdanning / Jeg deltar i eller skal delta i arbeidsrettet tiltak (beskrivelse: «Arbeidsrettet tiltak er et tiltak gjennom Nav som skal hjelpe deg med å komme i arbeid») / Ingen av disse gjelder for meg | Alltid | Påkrevd | `utdanningOgTiltak.aktivitet` → `UTDANNING` / `ARBEIDSRETTET_TILTAK` / `INGEN` |
| Hvilken skole studerer du ved? | Tekst | Utdanning | Påkrevd, maks 200 tegn | `utdanning.studiested` |
| Hva studerer du? | Tekst | Utdanning | Påkrevd, maks 200 tegn | `utdanning.studie` |
| Fra dato / Til dato | DatePicker (dd.mm.åååå) | Utdanning | Begge påkrevd, gyldig dato, fra ≤ til | `utdanning.startDato`, `utdanning.sluttDato` (ISO) |
| Studerer du på heltid eller deltid? | Radio: Heltid / Deltid | Utdanning | Påkrevd | `utdanning.studieform` (`StudieformType`) |
| Hva er studieprosenten din? | Tall | Utdanning og deltid | Påkrevd, heltall 1–100 | `utdanning.studieprosent` |
| Hvilket arbeidsrettet tiltak deltar du i? | Tekst | Tiltak | Påkrevd, maks 200 tegn | `arbeidsrettetTiltak.tiltak` |
| Gjennomfører du tiltakene på heltid eller deltid? | Radio: Heltid / Deltid | Tiltak | Påkrevd | `arbeidsrettetTiltak.omfang` (`TiltakOmfangType`) |
| Har du en aktivitetsplan i samarbeid med Nav? | Radio: Ja / Nei | Bare ved tiltak (Å1) | Påkrevd | `utdanningOgTiltak.aktivitetsplan` |

**Advarsler** (blokkerer ikke):
- Studieprosent < 50: «Ikke rett til omstillingsstønad» – «Du må studere minst 50 prosent for å ha rett til omstillingsstønad.»
- Ingen av disse: «Ikke rett til omstillingsstønad» – «Du må ta utdanning eller delta i arbeidsrettet tiltak for å få utvidet omstillingsstønad. Du kan fortsatt søke, men det kan hende søknaden blir avslått.»

---

## Steg 5 – Inntekt

Samme spørsmål som i OMS-søknaden (`ForventetInntektIAar`), men uten AFP. Gjenbruk eller kopier fra `omstillingsstoenad-ui/src/components/soknad/6-inntekten-din/fragmenter/ForventetInntektIAar.tsx` og tilhørende RHF-komponenter.

**Ingress:** «Oppgi hvor mye du forventer å tjene i år, fra januar til desember. Beløpet skal være før skatt og oppgis i norske kroner.»

| Felt | Type | Vises når | Validering | Kontrakt |
|------|------|-----------|------------|----------|
| Arbeidsinntekt og andre utbetalinger (med ReadMore) | Beløp | Alltid | Påkrevd | `inntekt.arbeidsinntekt` |
| Næringsinntekt (med ReadMore) | Beløp, standard 0 | Alltid | Påkrevd | `inntekt.naeringsinntekt.inntekt` |
| Inntekter fra utland (med ReadMore) | Beløp, standard 0 | Alltid | Påkrevd | `inntekt.inntektFraUtland` |
| Har du andre inntekter? | Radio: Ja / Nei / Vet ikke | Alltid | Påkrevd | `inntekt.andreInntekter.valg` |
| Sum andre inntekter | Beløp | Andre inntekter = Ja | Påkrevd | `inntekt.andreInntekter.inntekt` |
| Hva slags inntekter? | Textarea | Andre inntekter = Ja | Påkrevd, ikke bare mellomrom, maks 1000 tegn | `inntekt.andreInntekter.beskrivelse` |
| Er det noe du vet om i dag som kan påvirke inntekten din fremover? | Radio: Ja / Nei / Vet ikke | Alltid | Påkrevd | `inntekt.noeSomKanPaavirkeInntekten.valg` |
| Hva er grunnen til at inntekten din endrer seg? | Select (`GrunnTilPaavirkelseAvInntekt`) | Påvirke = Ja | Påkrevd | `noeSomKanPaavirkeInntekten.grunnTilPaavirkelseAvInntekt` |
| Beskriv endringen | Textarea | Påvirke = Ja og grunn = `ANNEN_GRUNN` | Påkrevd, ikke bare mellomrom, maks 1000 tegn (som i OMS) | `noeSomKanPaavirkeInntekten.beskrivelse` |

`inntekt.afpInntekt` sendes som `null`.

ReadMore-innholdet til de tre beløpsfeltene følger OMS-søknaden på nb/nn/en. Arbeidsinntekt og sum andre inntekter har ingen standardverdi. Mellomrom fjernes fra alle beløp ved lagring av steget og i kontraktmappingen, uten å konvertere til tall eller runde av.

Oppfølgingsverdier fjernes også fra kladdens standardverdier når et felt skjules. Hvis feltet vises igjen i samme steg, skal det være tomt. Forrige steg og Fortsett senere kan lagre ubesvarte spørsmål uten å sette et svar.

### Forventet inntekt neste år

Fra og med 1. oktober til og med 31. desember hvert år vises en egen seksjon etter inneværende år, med samme utforming og ReadMore-innhold. Ingressen er «Oppgi hvor mye du forventer å tjene neste år, fra januar til desember. Beløpet skal være før skatt og oppgis i norske kroner.» Spørsmålet om andre inntekter er «Kommer du til å ha andre inntekter?». De øvrige spørsmålene og valideringsreglene er som for inneværende år.

Feltene lagres separat i kladden som `arbeidsinntektNesteAar`, `naeringsinntektNesteAar`, `inntektFraUtlandNesteAar`, `andreInntekterNesteAar` og `noeSomKanPaavirkeInntektenNesteAar`. De tre beløpene har standardverdi 0, som i skissen. Alle tre beløp og begge radiovalg er påkrevd før Neste når seksjonen vises. Oppfølgingsfeltene er påkrevd etter samme regler som inneværende år og fjernes når de skjules. Kladd kan fortsatt være ufullstendig.

Utenfor oktober–desember skal neste års felt verken vises eller valideres. Eventuelle verdier fra kladden fjernes ved lagring av inntektssteget og vises ikke i oppsummeringen utenfor perioden.

Neste års svar lagres i kladd og vises som en egen svargruppe under «Inntekt» i oppsummeringen, sammen med inneværende år og én felles «Endre svar»-lenke. Kontrakten beholder `inntekt: ForventetInntektIAar` for inneværende år og legger til `inntektNesteAar: ForventetInntektTilNesteAar? = null`. Eksisterende søknader uten det nye feltet kan fortsatt leses. Versjon og PDF-template er uendret.

Frontendmappingen sender `inntektNesteAar` i oktober–desember og krever da alle beløp, radiovalg og aktuelle oppfølgingssvar. Beløp normaliseres på samme måte som for inneværende år. Skjulte oppfølgingssvar utelates. Utenfor perioden utelates hele `inntektNesteAar`, selv om kladden inneholder gamle verdier. Spørsmål og svar sendes på valgt språk, med «Kommer du til å ha andre inntekter?» for neste år.

Kontrakten er publisert med taggen `common.2026.11.27-12.04.24b609e286d5`. Versjonskatalogene i `pensjon-etterlatte` og `pensjon-etterlatte-saksbehandling` er oppdatert lokalt til Maven-versjonen `2026.11.27-12.04.24b609e286d5`.

Typst-malen `utvidet_omstillingsstoenad_v1` i `ey-pdfgenrs` viser en egen bolk for neste års inntekt når `inntektNesteAar` finnes i søknaden. Da heter bolkene «Forventet inntekt i år» og «Forventet inntekt neste år», med oversettelser på nn/en. Spørsmål og svar hentes fra kontrakten. Begge år følger de samme reglene for oppfølgingssvar. Uten neste års felt, eller med eksplisitt `null`, beholder PDF-en dagens inntektsbolk. PDF-en bruker søknadens innhold, ikke datoen dokumentet genereres.

Oppdatert `ey-pdfgenrs`, mottak og Gjenny må deployes før neste års inntekt tas i bruk gjennom hele løpet. Innsending til journalført PDF må fortsatt verifiseres i dev.

---

## Steg 6 – Dokumentasjon (WIP)

Tom side med tittel og navigasjon inntil Å4 er avklart. Ingen felt og ingen kontraktfelt.

**Mangler før 6.8** (B6, spørsmålene står under Å14 i [beslutninger.md](beslutninger.md)):

- om steget vises for alle aktiviteter i steg 4, også «Ingen av disse»
- om vedlegg er påkrevd, og eventuelle valg som «sender senere» eller «har sendt før», med kontraktfelt
- dokumenttyper, og om bruker velger type eller typen settes ut fra steg 4
- tittel, ingress og hjelpetekst på nb/nn/en, også hva bruker ikke skal sende
- filkrav (PDF, PNG og JPEG, 10 MB per fil, 10 filer, 30 MB totalt) og feilmeldinger for hver avvisningskode, 409, 503 og `VEDLEGG_MOTTAK_AV`
- hvordan «Dokumenter» vises i oppsummeringen
- tekst om ettersending i steget og på kvitteringen

Teknisk grunnlag finnes: endpoints, koder og grenser står i [vedlegg.md](vedlegg.md), og node-serveren har mock for vedlegg (`yarn start:utvidet-oms`).

**Midlertidige valg for 6.8** (utvikleren 2026-12-09, til Å14 er avklart):

- **Valgfritt:** Bruker kan gå videre og sende inn uten vedlegg. Uten vedlegg vises en advarsel som ikke blokkerer (B3). Teksten avklares med innholdsdesign.
- **Dokumenttype fra steg 4:** Bruker velger ikke type. `UTDANNING` gir `UTDANNING`, og `ARBEIDSRETTET_TILTAK` gir `ARBEIDSRETTET_TILTAK`. **Agentens forslag:** «Ingen av disse» gir `ANNET`. Filer som er lastet opp, beholder typen hvis bruker endrer svaret i steg 4 etterpå.
- **Kontrakt:** Ingen nye felt før 6.1. Innsendingen tar med alle opplastede vedlegg fra tabellen (B14).

---

## Steg 7 – Oppsummering

- **Veilederboble:** «Nå kan du se over at alt er riktig før du sender inn søknaden. Du kan endre opplysningene hvis de er feil. Når du har sendt inn søknaden kommer du til en kvitteringsside med informasjon om veien videre.»
- **Seksjoner** (Aksel `FormSummary`): Personopplysninger (lenke til Folkeregisteret, ikke «Endre svar») · Situasjonen din i dag · Utdannelse og tiltak · Inntekt · Dokumenter. Hver seksjon unntatt Personopplysninger har «Endre svar», som fører til steget.
- Under «Inntekt» grupperes svarene som «Forventet inntekt i år» og, i oktober–desember når neste års svar finnes, «Forventet inntekt neste år». Gruppene bruker `FormSummary.Answer` med `Label` og `Value`, og en nestet `FormSummary.Answers` i hver `Value`, etter Aksels mønster for grouped answers. Seksjonen har én felles «Endre svar»-lenke til inntektssteget.
- **Visning:** Bare felt som er besvart vises. Spørsmålstekstene er de samme som i steget (Å6). Datoer vises som «Fra dd.mm.åååå / Til dd.mm.åååå», og beløp med tusenskille.
- **Under seksjonene:** «Sist lagret: {dato} kl. {tid}»
- **Knapper:** `Forrige steg`, `Send søknad`, `Fortsett senere` og `Slett søknaden`
- **Send søknad:** Frontend-state mappes til `UtvidetOmstillingsstoenad` og sendes med `POST /api/api/soeknad`. Ved suksess navigeres bruker til kvitteringen. Feil håndteres som i `omstillingsstoenad-ui`: bruker blir værende på siden og får en feilmelding.
- Innsendingen bruker `{ soeknader: [søknaden] }`, som i de andre søknadene. Node-serveren setter `imageTag`. Knappen viser lasting mens kallet pågår, og nye klikk, Forrige steg og Avbryt blokkeres. Ved feil beholdes svarene, feilmeldingen får fokus, og bruker kan prøve igjen. Søknadsstate nullstilles først når kvitteringssiden er åpnet, slik at samtykkesjekken ikke sender bruker til forsiden.

---

## Steg 8 – Kvittering

- **Suksess-alert:** «Søknaden er sendt inn!» – «Vi har mottatt søknaden din om utvidet omstillingsstønad. Saken er til behandling hos Nav. Vi tar kontakt med deg hvis vi trenger mer informasjon eller dokumentasjon fra deg.»
- **Dette skjer videre:** Bruker får varsel på SMS eller e-post når saken er behandlet. Teksten lenker til «mitt Nav» og «forventet behandlingstid».
- **Du kan også ha rett til andre stønader:** «Når du er i utdanning eller tiltak, kan du ha rett til andre stønader.» Lenkepanelene er:
  - «Stønad til skolepenger» – «Stønaden kan dekke studieavgift, semesteravgift og eksamensgebyr.»
  - «Tilleggsstønader» – «Stønaden kan dekke utgifter til barnepass, læremidler, daglig reise, reise til samling, bolig og overnatting, flytting, og reise på grunn av oppstart, avslutning eller hjemreise.»
- **Info-alert:** «Husk å melde fra om endringer» lenker til «hvilke endringer du må melde i fra om for omstillingsstønad».
- **Knapp:** `Gå til Mitt Nav`
