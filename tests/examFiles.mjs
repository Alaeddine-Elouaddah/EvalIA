import assert from 'node:assert/strict'
import { example, parseExam } from '../frontend/src/pages/teacher/examFiles.ts'

const file = (value, suffix='json') => new File([value], 'essai.'+suffix)
const json = rows => file(JSON.stringify(rows))
const [headers, sample] = example
const parsed = await parseExam(json(example))
assert.equal(parsed.questions[0].options[0].isCorrect,true)
assert.equal(parsed.questions[0].points,1)
const both = [...sample]
both[4] = 'multiple'
both[6] = 'A|B'
both[5] = '2,5'
const multiple = await parseExam(json([headers,both]))
assert.equal(multiple.questions[0].points,2.5)
assert.ok(multiple.questions[0].options.every(o=>o.isCorrect))
for (const [index,value] of [[0,''],[1,''],[2,301],[3,' '],[4,'other'],[5,0],[5,0.11],
    [6,''],[6,'F'],[6,'A|B'],[9,'4'],[9,'']]) {
  const invalid = [...sample]
  invalid[index] = value
  await assert.rejects(parseExam(json([headers,invalid])),/Ligne 2/)
}
await assert.rejects(parseExam(json([headers,...Array(201).fill(sample)])),/200/)
await assert.rejects(parseExam(file('x'.repeat(2000001))),/2 Mo/)
await assert.rejects(parseExam(file('invalide','txt')),/Format/)
await assert.rejects(parseExam(file('incorrect','csv')))
await assert.rejects(parseExam(file('incorrect','xlsx')))
console.log('PASS import, barèmes, corrections multiples et 17 fichiers invalides')
