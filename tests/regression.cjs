// Run only against the disposable local PostgreSQL and WAR described in tests/README.md.
const assert = require('node:assert/strict')
const { execFileSync } = require('node:child_process')
const base = 'http://127.0.0.1:18890'
const sql = query => execFileSync('psql', ['-XAt', '-v', 'ON_ERROR_STOP=1', '-c', query]).toString().trim()
const exam = require('./test_exam.json')
const path = '/exams'
async function api(url, user, body, expected = 200, method = body ? 'POST' : 'GET') {
  const multipart = body instanceof FormData
  const res = await fetch(base + '/evalia/api' + url, {
    method, headers: { ...(user ? { Authorization: 'Bearer ' + user.token } : {}),
      ...(!multipart ? { 'Content-Type': 'application/json' } : {}) },
    body: multipart ? body : JSON.stringify(body),
  })
  const text = await res.text()
  console.log(method, url.replace(/join\/.+/, 'join/***'), res.status)
  if (expected) assert.equal(res.status, expected, res.ok ? url : text.slice(0, 160))
  if (!expected) return res.status
  return res.headers.get('content-type')?.includes('json') && text ? JSON.parse(text) : text
}

async function main() {
  assert.equal(process.env.PGHOST, '127.0.0.1')
  assert.equal(process.env.PGPORT, '55489')
  assert.equal(process.env.PGUSER, 'audit')
  assert.equal(sql('select count(*) from evalia_users'), '0')
  await api('/ping')
  const account = { name: 'Ada Test', email: 'ada@example.org', password: 'Test1234' }
  const register = body => api('/auth/register', null, body, 201)
  await api('/auth/register', null, { ...account, email: 'x@' }, 400)
  await api('/auth/register', null, { ...account, name: ' ' }, 400)
  const s = await register(account)
  await api('/auth/register', null, account, 409)
  const other = await register({ ...account, name: 'Bob Test', email: 'bob@example.org' })
  for (const email of ['t@example.org', 'u@example.org']) await register({ ...account, name: 'Prof Test', email })
  sql("update evalia_users set role='TEACHER' where email in ('t@example.org','u@example.org')")
  const login = email => api('/auth/login', null, { email, password: account.password })
  const t = await login('t@example.org'), u = await login('u@example.org')
  await api('/auth/profile', null, undefined, 401)
  await api('/auth/profile', s, { name: account.name, email: account.email, currentPassword: account.password }, 200, 'PUT')
  await api(path + '/my', s, undefined, 403)
  const x = { ...exam, title: 'Calcul pondéré', subject: 'Algo', status: 'published',
    durationMinutes: 10, accessMode: 'direct', revealResults: false }
  x.questions[0].points = 3
  x.questions[1].points = 1
  await api(path, s, x, 403)
  await api(path, t, { ...x, questions: [{ ...x.questions[0], points: 0 }] }, 400)
  const direct = await api(path, t, x, 201)
  const p = path + '/' + direct.id
  assert.equal((await api(p, t)).accessMode, 'direct')
  for (const [verb, payload] of [['GET'], ['PUT', x], ['DELETE']]) {
    assert.ok([403, 404].includes(await api(p, u, payload, 0, verb)))
  }
  await api(p, t, x, 200, 'PUT')
  const start = () => api(p + '/start', s, {})
  const [first, second] = await Promise.all([start(), start()])
  assert.ok(first.sessionId && first.remainingSeconds > 0)
  assert.equal(first.sessionId, second.sessionId)
  assert.ok(first.questions.every(q => !q.explanation && q.options.every(o => !o.correct)))
  const answers = [[0], [2]]
  const send = () => api(p + '/attempts', s, { sessionId: first.sessionId, answers }, 0)
  await api(p + '/attempts', s, { sessionId: first.sessionId, answers: [] }, 400)
  assert.deepEqual((await Promise.all([send(), send()])).sort(), [201, 409])
  const again = await start()
  assert.notEqual(again.sessionId, first.sessionId)
  const hidden = await api(p + '/attempts', s, { sessionId: again.sessionId, answers }, 201)
  assert.ok(hidden.score == null && hidden.correctCount == null)
  assert.ok((await api(path + '/attempts/my', s)).every(a => a.score == null && a.correctCount == null))
  const grades = await api(path + '/grades', t)
  assert.deepEqual(grades.map(g => g.score), [75, 75])
  assert.equal((await api(path + '/students', t)).length, 1)
  assert.equal((await api(path + '/grades', u)).length, 0)
  assert.equal((await api(path + '/students', u)).length, 0)
  await api(p, t, x, 409, 'PUT')
  const exp = await api(p + '/start', other, {})
  sql("update exam_sessions set deadline=now()-interval '1 second' where not completed")
  await api(p + '/attempts', other, { sessionId: exp.sessionId, answers }, 409)
  await api(p + '/start', other, {}, 410)
  const coded = await api(path, t, { ...x, accessMode: 'code', title: 'Examen privé', revealResults: true }, 201)
  const c = path + '/' + coded.id
  await api(c + '/start', s, {}, 403)
  assert.deepEqual((await api(path + '/available', s)).map(y => y.id), [direct.id])
  await api(c + '/access', t, { enabled: false }, 200, 'PATCH')
  const { accessCode: code, accessEnabled } = await api(c + '/regenerate-code', t, {})
  assert.equal(accessEnabled,false)
  await api(path + '/join/' + code, s, undefined, 403)
  await api(c + '/access', t, { enabled: true }, 200, 'PATCH')
  assert.equal((await api(path + '/join/' + code, s)).questions.length, 0)
  const session = await api(c + '/start', s, { code })
  assert.equal((await api(c + '/attempts', s, { sessionId: session.sessionId, answers }, 201)).score, 75)
  const future = await api(path, t, { ...x, opensAt: '2099-01-01T09:00' }, 201)
  await api(path + '/' + future.id + '/start', s, {}, 403)
  await api(path + '/' + future.id, t, undefined, 200, 'DELETE')
  const shuffled = await api(path, t, { ...x, title: 'Ordre variable', randomizeQuestions: true, revealResults: true }, 201)
  const shufflePath = path + '/' + shuffled.id
  const shuffledSession = await api(shufflePath + '/start', s, {})
  const shuffledAnswers = shuffledSession.questions.map(q => q.questionType === 'SINGLE' ? [0] : [0, 1])
  assert.equal((await api(shufflePath + '/attempts', s, { sessionId: shuffledSession.sessionId, answers: shuffledAnswers }, 201)).score, 100)
  await api(shufflePath, t, undefined, 200, 'DELETE')
  const draft = await api(path, t, { ...x, title: 'Brouillon', status: 'draft', accessEnabled: false }, 201)
  const draftPath = path + '/' + draft.id
  await api(draftPath + '/start', s, {}, 403)
  assert.equal((await api(draftPath, t, x, 200, 'PUT')).accessEnabled, true)
  await api(draftPath + '/access', u, { enabled: false }, 404, 'PATCH')
  await api(draftPath, t, undefined, 200, 'DELETE')
  const programs = path + '/programs'
  const stats = path + '/statistics'
  await api(stats, s, undefined, 403)
  assert.deepEqual(await api(stats, u), { exams: 0, active: 0, students: 0, copies: 0, average: '—' })
  const assign = (program, actor = t, expected = 200) =>
    api(programs, actor, { email: s.email, program }, expected, 'PUT')
  await assign('eng-il', s, 403)
  await assign('invalid', t, 400)
  await assign('eng-il', u)
  assert.deepEqual(await api(programs, t), [])
  const targets = ['eng-il', 'eng-deis']
  const restricted = await api(path, t, { ...x, targets }, 201)
  const privateCode = await api(path, t, { ...x, targets, accessMode: 'code' }, 201)
  const rp = path + '/' + restricted.id
  const cp = path + '/' + privateCode.id
  const key = { code: privateCode.accessCode }
  const join = path + '/join/' + key.code
  await api(rp + '/student', s, undefined, 404)
  await assign('eng-mgsi')
  assert.ok(!(await api(path + '/available', s)).some(y => y.id === restricted.id))
  await api(rp + '/start', s, {}, 403)
  await api(join, s, undefined, 404)
  await api(cp + '/start', s, key, 403)
  await assign('eng-deis')
  assert.ok((await api(path + '/available', s)).some(y => y.id === restricted.id))
  await api(rp + '/student', s)
  await api(join, s)
  await api(cp + '/start', s, key)
  const begun = await api(rp + '/start', s, {})
  await assign('')
  await api(rp + '/attempts', s, { answers, sessionId: begun.sessionId }, 409)
  await api(cp, t, undefined, 200, 'DELETE')
  await api(rp, t, undefined, 200, 'DELETE')
  console.log('PASS filières, séparation enseignants, code, accès direct et révocation')
  const expectedStats = () => {
    const teacher = Number(t.id)
    const values = sql(`SELECT count(*), count(*) FILTER (WHERE status='published' AND access_enabled
      AND coalesce(opens_at, '-infinity') <= timezone('Africa/Casablanca', now())
      AND coalesce(closes_at, 'infinity') > timezone('Africa/Casablanca', now()))
      FROM exams WHERE teacher_id=${teacher} AND archived_at IS NULL`).split('|')
    const grades = sql(`SELECT student_id,score FROM exam_attempts WHERE exam_id IN
      (SELECT id FROM exams WHERE teacher_id=${teacher})`).split('\n').map(line => line.split('|'))
    return { exams: +values[0], active: +values[1], students: new Set(grades.map(row => row[0])).size,
      copies: grades.length, average: (grades.reduce((total, row) => total + Number(row[1]), 0) / grades.length / 5).toFixed(1) }
  }
  assert.deepEqual(await api(stats, t), expectedStats())
  const form = new FormData()
  form.append('file', new Blob(['invalid']), 'test.pdf')
  await api('/ai/generate', null, form, 401)
  await api('/ai/generate?nb=0', s, form, 400)
  await api('/ai/generate', t, form, 400)
  // Minimal one-page PDF with selectable text. No external call without an explicit opt-in.
  const live = process.env.EVALIA_TEST_GEMINI === '1'
  if (live || process.env.EVALIA_TEST_NO_AI === '1') {
    assert.ok(!(live && process.env.EVALIA_TEST_NO_AI === '1'), 'Choose one AI test mode')
    const data = 'BT /F1 10 Tf 20 220 Td (Prime numbers have exactly two positive divisors.) Tj ' +
      '0 -16 Td (Two is the only even prime. Three and five are prime.) Tj ' +
      '0 -16 Td (Four and six are composite. One is neither.) Tj ET'
    const objects = ['<< /Type /Catalog /Pages 2 0 R >>',
      '<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
      '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 300] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>',
      '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
      '<< /Length ' + data.length + ' >>\nstream\n' + data + '\nendstream']
    let pdf = '%PDF-1.4\n', xref = 'xref\n0 6\n0000000000 65535 f \n'
    objects.forEach((o, i) => {
      xref += String(pdf.length).padStart(10, '0') + ' 00000 n \n'
      pdf += (i + 1) + ' 0 obj\n' + o + '\nendobj\n'
    })
    pdf += xref + 'trailer\n<< /Root 1 0 R /Size 6 >>\nstartxref\n' + pdf.length + '\n%%EOF'
    form.set('file', new Blob([pdf], { type: 'application/pdf' }), 'cours.pdf')
    const generated = await api('/ai/generate?nb=2&language=en&difficulty=hard&level=L2&responseType=multiple',
      t, form, live ? 200 : 503)
    if (live) {
      assert.equal(generated.length, 2)
      const questions = generated.map(q => {
        assert.ok(q.question.trim() && q.options.length === 4 && q.correctIndices.length >= 2)
        return { question: q.question, questionType: 'MULTIPLE', points: 1,
          options: q.options.map((optionText, i) => ({ optionText, correct: q.correctIndices.includes(i) })) }
      })
      const saved = await api(path, t, { ...x, title: 'Gemini integration', questions, status: 'draft' }, 201)
      const reopened = await api(path + '/' + saved.id, t)
      assert.deepEqual(reopened.questions.map(q => q.question), questions.map(q => q.question))
      await api(path + '/' + saved.id, t, undefined, 200, 'DELETE')
      console.log('PASS Gemini live, PDF, génération et relecture')
    }
  }
  console.log('PASS API: score 75, masquage, concurrence, permissions, expiration')
  await require('./browser.cjs')({ base, s, t, code, expectedStats })
  await api(path + '/join/' + code, s, undefined, 404)
  await api(p, t, undefined, 200, 'DELETE')
  assert.ok(!(await api(path + '/my', t)).some(y => y.id === direct.id))
  assert.ok((await api(path + '/grades', t)).filter(g => g.examId === direct.id).length >= 2)
  assert.ok((await api(path + '/attempts/my', s)).some(g => g.examId === direct.id))
  await api(p + '/start', s, {}, 403)
  assert.deepEqual(await api(stats, t), expectedStats())
  console.log('PASS archivage et conservation')
  {
  const imported = (await api(path+'/my',t)).filter(a=>a.title==='Examen privé' && a.status==='draft')
  assert.equal(imported.length,3)
  for(const draft of imported) {
    assert.ok(!draft.accessEnabled && !draft.accessCode && !draft.participants)
    assert.equal(draft.questions[0].points,3)
    assert.equal(draft.questions[1].options.filter(o=>o.correct).length,2)
    assert.equal(draft.questions[0].explanation,x.questions[0].explanation)
  }
  console.log('PASS relecture des brouillons, points, réponses et explications')
  const advanced = {...x,title:'Remise programmée',maxAttempts:1,shuffleOptions:true,autoSubmit:true,
    revealResults:true,closesAt:'2090-01-01T10:00',publishAt:'2090-01-02T12:00'}
  await api(path,t,{...advanced,maxAttempts:0},400)
  await api(path,t,{...advanced,opensAt:'2091-02-03T10:30'},400)
  const closed = await api(path,t,{...advanced,closesAt:'2022-01-01T10:00'},201)
  await api(path+'/'+closed.id+'/student',s,undefined,403)
  await api(path+'/'+closed.id+'/start',s,{},403)
  const timed = await api(path,t,advanced,201)
  const route = path+'/'+timed.id
  const owned = await api(route,t)
  assert.equal(owned.maxAttempts,1)
  assert.ok(owned.autoSubmit && owned.shuffleOptions && owned.closesAt.startsWith('2090'))
  const session = await api(route+'/start',s,{})
  assert.deepEqual((await api(route+'/start',s,{})).questions,session.questions)
  const correct = session.questions.map((q,i)=>q.options.flatMap((o,k)=>
    owned.questions[i].options.find(a=>a.optionText===o.optionText).correct?[k]:[]))
  const body = {answers:[correct[0],[]],sessionId:session.sessionId}
  await api(route+'/progress',other,body,409,'PUT')
  await api(route+'/progress',s,body,200,'PUT')
  sql('UPDATE exam_sessions SET deadline=now()-interval \'1 second\' WHERE exam_id='+timed.id)
  for(let i=0;i<16 && sql('SELECT count(*) FROM exam_attempts WHERE exam_id='+timed.id)==='0';i++)
    await new Promise(r=>setTimeout(r,500))
  assert.equal(+sql('SELECT score FROM exam_attempts WHERE exam_id='+timed.id),75)
  assert.match((await api(route+'/start',s,{},403)).error,/tentatives atteint/)
  assert.ok(!(await api(path+'/available',s)).some(a=>a.id===timed.id))
  const history = async () => (await api(path+'/attempts/my',s)).find(a=>a.examId===timed.id)
  assert.equal((await history()).score == null,true)
  const another = await api(route+'/start',other,{})
  const hidden = await api(route+'/attempts',other,{sessionId:another.sessionId,answers},201)
  assert.equal(hidden.score == null,true)
  await api(route+'/start',other,{},403)
  sql("UPDATE exams SET publish_at='2020-01-01' WHERE id="+timed.id)
  assert.equal((await history()).score,75)
  assert.deepEqual(await api(stats,t),expectedStats())
  console.log('PASS échéances, mélange, remise automatique pondérée, limite et diffusion différée')
  }
}
main().catch(err => { console.error(err); process.exitCode = 1 })
