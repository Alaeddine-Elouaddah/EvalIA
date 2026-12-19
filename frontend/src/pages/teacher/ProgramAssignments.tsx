import { useEffect, useState } from 'react'
import { fetchAssignments, saveAssignment, type Assignment } from '../../api/exam'
import { getProgram, programGroups } from '../../data/programs.js'
import { Card } from '../../components/ui/Card'
import { Button } from '../../components/ui/Button'

export function ProgramAssignments() {
  const [rows, setRows] = useState<Assignment[]>([])
  const [email, setEmail] = useState('')
  const [program, setProgram] = useState('')
  const [busy, setBusy] = useState(true)
  const [message, setMessage] = useState('')
  useEffect(() => {
    let active = true
    fetchAssignments().then(data => { if (active) setRows(data) })
      .catch(() => { if (active) setMessage('Lecture des affectations impossible.') })
      .finally(() => { if (active) setBusy(false) })
    return () => { active = false }
  }, [])

  async function update(data: Assignment) {
    setBusy(true)
    setMessage('')
    try {
      setRows(await saveAssignment(data))
      setEmail('')
      setMessage(data.program ? 'Affectation enregistrée.' : 'Affectation retirée.')
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Enregistrement impossible.')
    } finally {
      setBusy(false)
    }
  }

  return <Card className="mb-5">
    <h2 className="font-bold text-ink">Affectations par filière</h2>
    <p className="mt-1 text-sm text-muted">Utilisez l’adresse du compte étudiant. Une affectation remplace la précédente pour vos examens uniquement. Un changement peut empêcher une remise en cours.</p>
    <form className="mt-4 flex flex-wrap gap-3" onSubmit={event => {
      event.preventDefault()
      if (!busy && program) void update({ email: email.trim(), program })
    }}>
      <input aria-label="E-mail du compte étudiant" type="email" required value={email} onChange={e => setEmail(e.target.value)}
        className="min-w-0 flex-auto rounded-lg border border-line p-2 text-sm" placeholder="E-mail du compte étudiant" />
      <select aria-label="Filière à affecter" className="min-w-0 max-w-full flex-1 basis-60 rounded-lg border border-line p-2 text-sm" required
        value={program} onChange={e => setProgram(e.target.value)}>
        <option value="">Choisir une filière</option>
        {programGroups.map(group => <optgroup key={group.id} label={group.cycle}>
          {group.programs.map(p => <option key={p.id} value={p.id}>{p.label}</option>)}
        </optgroup>)}
      </select>
      <Button type="submit" disabled={busy}>Affecter</Button>
    </form>
    {message && <p role="status" className="mt-3 text-sm">{message}</p>}
    <details className="mt-3 text-sm">
      <summary className="cursor-pointer font-semibold">Affectations ({rows.length})</summary>
      {rows.map(row => <div className="flex flex-wrap items-center justify-between gap-2 border-b border-line py-2" key={row.email}>
        <span className="break-all">{row.email} · {getProgram(row.program)?.label}</span>
        <button className="p-2 text-danger" disabled={busy} onClick={() => {
          if (window.confirm('Retirer cette affectation pour ' + row.email + ' ?')) void update({ ...row, program: '' })
        }}>Retirer</button>
      </div>)}
    </details>
  </Card>
}
