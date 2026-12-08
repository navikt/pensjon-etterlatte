import type { Inntekt } from '../typer/skjema'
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
    const klargjortInntekt:Inntekt = {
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
        }
    };

    if(erMellomOktoberogDesember()) {
        if(data.arbeidsinntektNesteAar !== undefined) {
            klargjortInntekt.arbeidsinntektNesteAar = normaliserBeloep(data.arbeidsinntektNesteAar) 
        }

        if(data.naeringsinntektNesteAar !== undefined) {
            klargjortInntekt.naeringsinntektNesteAar = normaliserBeloep(data.naeringsinntektNesteAar)
        }

        if(data.inntektFraUtlandNesteAar !== undefined) {
            klargjortInntekt.inntektFraUtlandNesteAar = normaliserBeloep(data.inntektFraUtlandNesteAar)
        }

        if(data.andreInntekterNesteAar) {
            klargjortInntekt.andreInntekterNesteAar = {
                valg: data.andreInntekterNesteAar.valg,
                ...(data.andreInntekterNesteAar.valg === 'JA'
                    ? {
                            inntekt:
                                data.andreInntekterNesteAar.inntekt === undefined
                                    ? undefined
                                    : normaliserBeloep(data.andreInntekterNesteAar.inntekt),
                            beskrivelse: data.andreInntekterNesteAar.beskrivelse,
                        }
                    : {}),
            }
        }

        if(data.noeSomKanPaavirkeInntektenNesteAar) {
            klargjortInntekt.noeSomKanPaavirkeInntektenNesteAar = {
                valg: data.noeSomKanPaavirkeInntektenNesteAar.valg,
                ...(data.noeSomKanPaavirkeInntektenNesteAar.valg === 'JA'
                    ? {
                            grunnTilPaavirkelseAvInntekt: data.noeSomKanPaavirkeInntektenNesteAar.grunnTilPaavirkelseAvInntekt,
                            ...(data.noeSomKanPaavirkeInntektenNesteAar.grunnTilPaavirkelseAvInntekt === 'ANNEN_GRUNN'
                                ? { beskrivelse: data.noeSomKanPaavirkeInntektenNesteAar.beskrivelse }
                                : {}),
                        }
                    : {}),
            }
        }
    }
        
    return klargjortInntekt;
}
