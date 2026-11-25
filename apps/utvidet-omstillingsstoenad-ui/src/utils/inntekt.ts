import { Inntekt } from '../typer/skjema'
import { erMellomOktoberogDesember } from './dato'

export const normaliserBeloep = (verdi: string) => verdi.replace(/\s/g, '')

export const erGyldigBeloep = (verdi: string) => /^\d+$/.test(normaliserBeloep(verdi))

export const formaterBeloep = (verdi: string) => {
    const normalisert = normaliserBeloep(verdi)
    if (!/^\d+$/.test(normalisert)) return verdi
    // ^0+(?=\d): fjerner ledende nuller, men beholder én null hvis hele tallet er 0.
    const utenLedendeNuller = normalisert.replace(/^0+(?=\d)/, '')
    // \B(?=(\d{3})+(?!\d)): setter inn mellomrom som tusenskille.
    return utenLedendeNuller.replace(/\B(?=(\d{3})+(?!\d))/g, ' ')
}

export const klargjoerInntekt = (data: Inntekt): Inntekt => {
    const andre = data.andreInntekter
    const endring = data.noeSomKanPaavirkeInntekten
    const andreNesteAar = data.andreInntekterNesteAar
    const endringNesteAar = data.noeSomKanPaavirkeInntektenNesteAar
    return {
        arbeidsinntekt: normaliserBeloep(data.arbeidsinntekt),
        naeringsinntekt: normaliserBeloep(data.naeringsinntekt),
        inntektFraUtland: normaliserBeloep(data.inntektFraUtland),
        andreInntekter: {
            valg: andre?.valg,
            ...(andre?.valg === 'JA'
                ? {
                      inntekt: andre.inntekt === undefined ? undefined : normaliserBeloep(andre.inntekt),
                      beskrivelse: andre.beskrivelse,
                  }
                : {}),
        },
        noeSomKanPaavirkeInntekten: {
            valg: endring?.valg,
            ...(endring?.valg === 'JA'
                ? {
                      grunnTilPaavirkelseAvInntekt: endring.grunnTilPaavirkelseAvInntekt,
                      ...(endring.grunnTilPaavirkelseAvInntekt === 'ANNEN_GRUNN'
                          ? { beskrivelse: endring.beskrivelse }
                          : {}),
                  }
                : {}),
        },
        ...(erMellomOktoberogDesember()
            ? {
                  ...(data.arbeidsinntektNesteAar !== undefined
                      ? { arbeidsinntektNesteAar: normaliserBeloep(data.arbeidsinntektNesteAar) }
                      : {}),
                  ...(data.naeringsinntektNesteAar !== undefined
                      ? { naeringsinntektNesteAar: normaliserBeloep(data.naeringsinntektNesteAar) }
                      : {}),
                  ...(data.inntektFraUtlandNesteAar !== undefined
                      ? { inntektFraUtlandNesteAar: normaliserBeloep(data.inntektFraUtlandNesteAar) }
                      : {}),
                  ...(andreNesteAar
                      ? {
                            andreInntekterNesteAar: {
                                valg: andreNesteAar.valg,
                                ...(andreNesteAar.valg === 'JA'
                                    ? {
                                          inntekt:
                                              andreNesteAar.inntekt === undefined
                                                  ? undefined
                                                  : normaliserBeloep(andreNesteAar.inntekt),
                                          beskrivelse: andreNesteAar.beskrivelse,
                                      }
                                    : {}),
                            },
                        }
                      : {}),
                  ...(endringNesteAar
                      ? {
                            noeSomKanPaavirkeInntektenNesteAar: {
                                valg: endringNesteAar.valg,
                                ...(endringNesteAar.valg === 'JA'
                                    ? {
                                          grunnTilPaavirkelseAvInntekt: endringNesteAar.grunnTilPaavirkelseAvInntekt,
                                          ...(endringNesteAar.grunnTilPaavirkelseAvInntekt === 'ANNEN_GRUNN'
                                              ? { beskrivelse: endringNesteAar.beskrivelse }
                                              : {}),
                                      }
                                    : {}),
                            },
                        }
                      : {}),
              }
            : {}),
    }
}
