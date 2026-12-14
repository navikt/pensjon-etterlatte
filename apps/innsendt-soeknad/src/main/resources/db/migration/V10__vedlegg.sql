-- Vedlegg som bruker har lastet opp til en kladd. Fila ligger i bucketen med objektnavn vedlegg/{id}.
-- Ingen grant til cloudsqliamuser: filnavn kan inneholde personopplysninger.
CREATE TABLE vedlegg
(
    id           UUID PRIMARY KEY,
    soeknad_id   BIGINT      NOT NULL REFERENCES soeknad (id),
    status       TEXT        NOT NULL CHECK (status IN ('LAGRET', 'INNSENDT', 'SKAL_SLETTES')),
    dokumenttype TEXT        NOT NULL,
    filnavn      TEXT        NOT NULL, -- renset og avkortet, bare til visning for bruker
    stoerrelse   INT         NOT NULL, -- bytes i lagret PDF
    antall_sider INT         NOT NULL,
    sha256       TEXT        NOT NULL, -- av lagret PDF, kontrolleres når fila leses igjen
    noekkel_id   TEXT,                 -- satt hvis fila er kryptert i appen (Å16)
    opprettet    TIMESTAMPTZ NOT NULL DEFAULT now(),
    innsendt     TIMESTAMPTZ,
    skal_slettes TIMESTAMPTZ
);

CREATE INDEX vedlegg_soeknad_idx ON vedlegg (soeknad_id);
CREATE INDEX vedlegg_skal_slettes_idx ON vedlegg (skal_slettes) WHERE status = 'SKAL_SLETTES';
