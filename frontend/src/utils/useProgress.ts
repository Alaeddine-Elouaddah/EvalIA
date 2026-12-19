import { useEffect, useRef, useState } from 'react'
import { saveProgress } from '../api/exam'
import type { ExamDTO } from '../types'

export function useProgress(exam: ExamDTO | null, answers: number[][], expired: boolean) {
  const [message, setMessage] = useState('')
  const queue = useRef(Promise.resolve())
  const snapshot = JSON.stringify(answers)
  const session = exam?.sessionId
  const id = exam?.id
  const enabled = exam?.autoSubmit
  useEffect(() => {
    if (!id || !enabled || !session || expired) return
    let current = true
    queue.current = queue.current.then(async () => {
      if (!current) return
      setMessage('Enregistrement…')
      try {
        await saveProgress(id, session, JSON.parse(snapshot))
        if (current) setMessage('Réponses enregistrées pour la remise automatique')
      } catch {
        if (current) setMessage('Échec de sauvegarde. Vérifie ta connexion et modifie ta réponse.')
      }
    })
    return () => { current = false }
  }, [id, enabled, session, snapshot, expired])
  if (!enabled) return ''
  return expired ? 'Temps écoulé. Consulte ton historique pour vérifier la remise automatique.' : message
}
