import assert from 'node:assert/strict'
import { afterEach, describe, test } from 'node:test'
import config from './config'

describe('config', () => {
    const forrige = process.env.AUDIENCE

    afterEach(() => {
        if (forrige === undefined) delete process.env.AUDIENCE
        else process.env.AUDIENCE = forrige
    })

    test('kaster feil når en påkrevd miljøvariabel mangler', () => {
        delete process.env.AUDIENCE
        assert.throws(() => config.app.targetAudience, /Mangler miljøvariabelen AUDIENCE/)
    })

    test('gir verdien når miljøvariabelen er satt', () => {
        process.env.AUDIENCE = 'dev-gcp:etterlatte:innsendt-soeknad'
        assert.equal(config.app.targetAudience, 'dev-gcp:etterlatte:innsendt-soeknad')
    })
})
