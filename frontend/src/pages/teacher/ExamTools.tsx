import { useEffect, useState } from 'react'
import type { Content } from 'pdfmake/interfaces'
import { Button } from '../../components/ui/Button'
import { useTeacherData } from '../../data/useTeacherData'
import type { TeacherExamDraft } from '../../data/examAdapter'
import type { TeacherExam, TeacherResult } from '../../types/teacher'
import { download, example, gradesSheet, parseExam, sheet, type Format } from './examFiles'

function Action({label,run}:{label:string;run:()=>Promise<unknown>}) {
  const [busy,setBusy] = useState(false)
  const [error,setError] = useState('')
  return <div><Button variant="secondary" loading={busy} disabled={busy} onClick={async () => {
    setBusy(true)
    setError('')
    try { await run() } catch (err) { setError(err instanceof Error ? err.message : 'Opération impossible') }
    finally { setBusy(false) }
  }}>{label}</Button>{error && <p role="alert" className="text-sm text-red-700">{error}</p>}</div>
}

async function paper(exam: TeacherExam, corrected: boolean, print: boolean, qr?: string) {
  const popup = print ? window.open('','_blank') : null
  if (print && !popup) throw Error('Autorise les fenêtres d’impression pour EvalIA.')
  try {
    const pdf = (await import('pdfmake/build/pdfmake')).default
    pdf.addVirtualFileSystem((await import('pdfmake/build/vfs_fonts')).default)
    const title = qr ? 'Accès étudiant' : corrected ? 'Corrigé enseignant' : 'Sujet étudiant'
    const content: Content[] = [
      {columns:[
        {svg:'<svg xmlns="http://www.w3.org/2000/svg" width="26" height="26" viewBox="0 0 26 26"><rect width="26" height="26" rx="7" fill="#324FA3"/><path fill="white" d="M11 4 L13 11 L20 13 L13 15 L11 22 L9 15 L3 13 L9 11 Z M20 3 L21 6 L24 7 L21 8 L20 11 L19 8 L16 7 L19 6 Z"/></svg>',width:26},
        {text:'EvalIA  /  ENSIASD',margin:[8,4,0,0],bold:true,color:'#324FA3',fontSize:14},
        {text:title,alignment:'right',margin:[0,5,0,0],color:'#324FA3',fontSize:12},
      ]},
      {text:exam.title,fontSize:21,bold:true,margin:[0,20,0,6]},
      {text:exam.subject + '   •   ' + exam.durationMinutes + ' min   •   ' + exam.questions.length + ' questions',margin:[0,0,0,20]},
    ]
    if (qr) {
      content.push({image:qr,width:260,alignment:'center'}, {text:'Scanne le code et connecte-toi avec ton compte étudiant.',alignment:'center'})
    } else {
      if (!corrected) content.push('Nom et prénom ___________________________________   Groupe __________',
        {text:'N° étudiant _____________________                     Note ______ / 20', margin:[0,10,0,14]})
      exam.questions.forEach((q,n) => {
        const stack: Content[] = [
          {text:(n+1)+'. '+q.text+'   ('+(q.points ?? 1)+' pt • '+(q.type === 'single' ? 'choix unique' : 'choix multiple')+')', bold:true,margin:[0,12,0,4]},
          ...q.options.map((o,i) => ({
            text:(corrected && o.isCorrect ? '[X]  ' : '[   ]  ')+String.fromCharCode(65+i)+'. '+o.text,
            bold:corrected && o.isCorrect,color:corrected && o.isCorrect ? '#006443' : '#182137',
          })),
        ]
        if (corrected && q.explanation) stack.push({text:'Explication — '+q.explanation,italics:true,margin:[0,5,0,0]})
        content.push({stack,unbreakable:q.text.length + q.options.reduce((sum,o)=>sum+o.text.length,0) + (q.explanation?.length ?? 0) < 950})
      })
    }
    const doc = pdf.createPdf({content,pageSize:'A4',pageMargins:[42,45,42,55],
      defaultStyle:{fontSize:11,lineHeight:1.25},footer:(i,n)=>({text:'EvalIA   •   '+title+'   •   '+i+' / '+n,alignment:'center',fontSize:9})})
    if (popup) await doc.print(popup)
    else await doc.download(corrected ? 'corrige.pdf' : 'sujet.pdf')
  } catch (err) { popup?.close(); throw err }
}

export function ShareExam({exam}:{exam:TeacherExam}) {
  const [image,setImage] = useState('')
  const [message,setMessage] = useState('')
  const origin = import.meta.env.VITE_PUBLIC_URL || location.origin
  const url = new URL('/student/join',origin)
  if (exam.accessMode === 'direct') url.searchParams.set('id',exam.id)
  else url.searchParams.set('code',exam.accessCode ?? '')
  const link = url.href
  useEffect(() => {
    let active = true
    import('qrcode').then(qr => qr.default.toDataURL(link,{width:700,margin:4}))
      .then(src => { if (active) setImage(src) }).catch(() => setMessage('QR indisponible. Utilise le lien.'))
    return () => { active = false }
  },[link])
  if (exam.status !== 'published' || exam.accessEnabled === false) return null
  return <section className="my-4 rounded-xl border border-line p-3 text-center text-sm">
    <strong>Accès étudiant</strong>
    {image && <img className="mx-auto w-44" src={image} alt="QR code de l’examen" />}
    <a className="block break-all text-primary underline" href={link} target="_blank" rel="noreferrer">{link}</a>
    {['localhost','127.0.0.1','[::1]'].includes(url.hostname) && <p className="text-xs text-muted">Adresse locale. Pour un téléphone, ouvre EvalIA via son adresse réseau avant de partager.</p>}
    <div className="mt-3 flex flex-wrap justify-center gap-2">
      <Action label="Copier le lien" run={async () => {
        if (!navigator.clipboard) throw Error('Sélectionne le lien ci-dessus pour le copier.')
        await navigator.clipboard.writeText(link)
        setMessage('Lien copié.')
      }}/>
      {image && <><a className="self-center font-semibold text-primary" href={image} download="evalia-qr.png">Télécharger le QR</a>
        <Action label="Imprimer le QR" run={()=>paper(exam,false,true,image)}/></>}
    </div>
    <p role="status">{message}</p>
  </section>
}

const formats: Format[] = ['CSV','XLSX','JSON']
export function ExamFiles({exam}:{exam:TeacherExam}) {
  return <>
    <p className="text-sm text-muted">Ordre des questions {exam.randomizeQuestions ? 'aléatoire' : 'fixe'} · Ordre des propositions {exam.shuffleOptions ? 'aléatoire' : 'fixe'}</p>
    <p className="text-sm text-muted">Tentatives {exam.maxAttempts ?? 'illimitées'} · Fermeture {exam.closesAt?.replace('T',' ') ?? 'non définie'} · Remise {exam.autoSubmit ? 'automatique' : 'manuelle'} · Résultats {exam.revealResults ? exam.publishAt?.replace('T',' ') ?? 'immédiats' : 'masqués'}</p>
    <ShareExam exam={exam}/>
    <div className="flex flex-wrap gap-2">
      {[false,true].map(corrected => <div className="flex flex-wrap gap-2" key={String(corrected)}>
        {[false,true].map(print => <Action key={String(print)} label={(print?'Imprimer':'PDF')+(corrected?' corrigé':' sujet')} run={()=>paper(exam,corrected,print)}/>)}
      </div>)}
    </div>
    <p className="text-sm font-semibold">Fichiers enseignant avec réponses · ne pas distribuer</p>
    <div className="flex flex-wrap gap-2">{formats.map(fmt=><Action key={fmt} label={'Exporter '+fmt} run={()=>download(sheet(exam),fmt,'questions')}/>)}</div>
  </>
}

export function GradeFiles({results}:{results:TeacherResult[]}) {
  return results.length ? <div className="mt-3 flex flex-wrap gap-2">{formats.slice(0,2).map(fmt=>
    <Action key={fmt} label={'Notes '+fmt} run={()=>download(gradesSheet(results),fmt,'notes')}/>)}</div> : null
}

export function ExamImport() {
  const { saveExam } = useTeacherData()
  const [preview,setPreview] = useState<TeacherExamDraft>()
  const [message,setMessage] = useState('')
  const [busy,setBusy] = useState(false)
  return <details className="mb-5 rounded-xl border border-line bg-white p-4 text-sm">
    <summary className="cursor-pointer font-semibold text-primary">Importer un QCM</summary>
    <p className="my-3">Une ligne par question · 2 à 6 choix · single ou multiple · réponses A ou A|C. Les dates et filières seront à définir avant publication.</p>
    <div className="flex flex-wrap gap-2">{formats.map(fmt=><Action key={fmt} label={'Modèle '+fmt} run={()=>download(example,fmt,'modele')}/>)}</div>
    <input aria-label="Fichier QCM" className="my-3 max-w-full" type="file" disabled={busy} accept=".json,.xlsx,.csv" onChange={async e=>{
      const file = e.target.files?.[0]
      e.target.value = ''
      if (!file) return
      setPreview(undefined)
      setBusy(true)
      setMessage('Lecture…')
      try { setPreview(await parseExam(file)); setMessage('') }
      catch (err) { setMessage(err instanceof Error ? err.message : 'Fichier invalide') }
      finally { setBusy(false) }
    }}/>
    {preview && <div>
      <strong>{preview.title} · {preview.subject} · {preview.durationMinutes} min · {preview.questions.length} question(s)</strong>
      <ol className="my-3 max-h-56 list-decimal overflow-auto break-words pl-6">{preview.questions.map(q=>
        <li key={q.id}>{q.text} ({q.points} pt) — {q.options.map(o=>(o.isCorrect?'✓ ':'')+o.text).join(' / ')}</li>)}</ol>
      <Action label="Importer en brouillon" run={async ()=>{
        setBusy(true)
        try { await saveExam({...preview,status:'draft',accessEnabled:false});setPreview(undefined);setMessage('Brouillon importé.') }
        finally { setBusy(false) }
      }}/>
    </div>}
    <p role="status">{message}</p>
  </details>
}
