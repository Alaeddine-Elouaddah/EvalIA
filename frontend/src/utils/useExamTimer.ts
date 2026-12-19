import { useEffect, useState } from 'react'
import type { ExamDTO } from '../types'

export function useExamTimer(exam: ExamDTO | null) {
  const [seconds, setSeconds] = useState<number | null>(null)
  useEffect(() => {
    if (exam?.remainingSeconds == null) {
      return
    }
    const deadline = Date.now() + exam.remainingSeconds * 1000
    function tick() {
      setSeconds(Math.max(0, Math.ceil((deadline - Date.now()) / 1000)))
    }
    tick()
    const timer = window.setInterval(tick, 500)
    return () => window.clearInterval(timer)
  }, [exam])
  return {
    expired: exam?.remainingSeconds != null && seconds === 0,
    label: exam?.remainingSeconds == null || seconds == null ? '' : seconds === 0 ? 'Temps écoulé' :
      'Temps restant ' + Math.floor(seconds / 60) + ':' + String(seconds % 60).padStart(2, '0'),
  }
}
