import type { TeacherExam, TeacherResult } from '../../types/teacher'
import type { TeacherExamDraft } from '../../data/examAdapter'

type Row = (string | number)[]
export type Format = 'CSV' | 'XLSX' | 'JSON'
const headers = ['Titre','Matière','Minutes','Question','Type','Points','Réponses','Explication','A','B','C','D','E','F']
export const example = [headers, ['Exemple','Mathématiques',30,'Combien font 2 + 2 ?', 'single',1,'A','Addition','4','5','','','','']]
export function sheet(exam: TeacherExam): Row[] {
  if (exam.questions.some(q => q.options.length > 6)) throw Error('Ce modèle accepte six choix par question. Utilise le PDF pour conserver toutes les propositions.')
  return [headers, ...exam.questions.map(q => [
    exam.title,exam.subject,exam.durationMinutes,q.text,q.type,q.points ?? 1,
    q.options.flatMap((o,i) => o.isCorrect ? [headers[8+i]] : []).join('|'),
    q.explanation ?? '',...headers.slice(8).map((_,i) => q.options[i]?.text ?? ''),
  ])]
}

export function gradesSheet(results: TeacherResult[]) {
  return [['Étudiant','Courriel','Examen','Note /20','Remise','Statut'], ...results.map(r =>
    [r.studentName,r.studentEmail,r.examTitle,r.score ?? '',r.submittedAt ?? '',r.status])]
}

export async function download(rows: Row[], format: Format, name: string) {
  let blob: Blob
  if (format === 'JSON') {
    blob = new Blob([JSON.stringify(rows,null,2)],{type:'application/json'})
  } else if (format === 'CSV') {
    const csv = (await import('papaparse')).default
    const protectedRows = rows.map(row => row.map(v => typeof v === 'string' && /^[\s'=+@-]/.test(v) ? "'" + v : v))
    blob = new Blob(['\uFEFF',csv.unparse(protectedRows,{delimiter:';',quotes:true})],{type:'text/csv;charset=utf-8'})
  } else {
    const { Workbook } = (await import('exceljs')).default
    const book = new Workbook()
    const sheet = book.addWorksheet('EvalIA', {views:[{state:'frozen',ySplit:1}]})
    sheet.addRows(rows)
    sheet.getRow(1).font = {bold:true}
    sheet.columns.forEach(col => { col.width = 24 })
    blob = new Blob([await book.xlsx.writeBuffer()],{type:'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'})
  }
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = name + '.' + format.toLowerCase()
  a.click()
  setTimeout(() => URL.revokeObjectURL(a.href),60000)
}

async function read(file: File): Promise<Row[]> {
  if (file.size > 2_000_000) throw Error('Taille maximale de 2 Mo')
  if (/\.json$/i.test(file.name)) return JSON.parse(await file.text())
  if (/\.csv$/i.test(file.name)) {
    const csv = (await import('papaparse')).default
    const parsed = csv.parse<string[]>(await file.text(), {skipEmptyLines:'greedy'})
    if (parsed.errors.length) throw Error('CSV invalide. Utilise le modèle proposé.')
    return parsed.data.map(row => row.map(v => v.replace(/^'(?=[\s'=+@-])/,'') ))
  }
  if (!/\.xlsx$/i.test(file.name)) throw Error('Format attendu CSV, JSON ou XLSX')
  const { Workbook } = (await import('exceljs')).default
  const book = new Workbook()
  await book.xlsx.load(await file.arrayBuffer())
  const result: Row[] = []
  book.worksheets[0].eachRow(row => {
    if (row.cellCount > headers.length || result.length > 200) throw Error('Feuille trop grande')
    result.push(headers.map((_,i) => {
      const v = row.getCell(i+1).value ?? ''
      if (typeof v !== 'string' && typeof v !== 'number') throw Error('Utilise du texte ou des nombres sans formule')
      return v
    }))
  })
  return result
}

// Only question content is portable. Never import a session, audience, schedule or identifier.
export async function parseExam(file: File): Promise<TeacherExamDraft> {
  const rows = await read(file)
  if (!Array.isArray(rows) || rows.length < 2 || rows.length > 201 ||
      JSON.stringify(rows[0]) !== JSON.stringify(headers)) throw Error('Utilise le modèle fourni avec 1 à 200 questions.')
  const questions = rows.slice(1).map((row,i) => {
    const fail = (reason: string): never => { throw Error('Ligne ' + (i+2) + ' — ' + reason) }
    if (!Array.isArray(row) || row.length < 10 || row.length > headers.length ||
        row.some(v => typeof v !== 'string' && typeof v !== 'number')) fail('colonnes incorrectes')
    const [title,subject,duration,text,kind,weight,key,explanation,...options] = row.map(v => String(v).trim())
    if (!title || title.length > 200 || !subject || subject.length > 120 ||
        !/^\d+$/.test(duration) || +duration < 1 || +duration > 300 ||
        row.slice(0,3).some((v,k) => v !== rows[1][k])) fail('titre, matière ou durée incorrects ou différents')
    while (options.length && !options.at(-1)) options.pop()
    if (!text || options.length < 2 || options.includes('') || new Set(options).size !== options.length)
      fail('énoncé et 2 à 6 propositions distinctes et consécutives requis')
    const type: 'single'|'multiple' = kind === 'single' || kind === 'multiple' ? kind : fail('type single ou multiple requis')
    const keys = key.toUpperCase().split('|')
    if ((type === 'single' && keys.length !== 1) || new Set(keys).size !== keys.length ||
        keys.some(k => !headers.slice(8,8+options.length).includes(k))) fail('corrigé invalide')
    const points = Number(weight.replace(',','.'))
    if (!/^\d+([.,]\d)?$/.test(weight) || !(points > 0 && points <= 999.9)) fail('barème invalide')
    return {id:'q-'+i,text,type,points,explanation,options:options.map((text,n) =>
      ({id:'o-'+i+'-'+n,text,isCorrect:keys.includes(headers[8+n])}))}
  })
  return {title:String(rows[1][0]).trim(),subject:String(rows[1][1]).trim(),durationMinutes:Number(rows[1][2]),
    mode:'manual',date:'',questions}
}
