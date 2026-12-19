import type { ExamAttemptDTO, ExamDTO, ExamSummary, TeacherStudentDTO } from '../types'
import { getStoredToken } from './auth'

async function requestJson<T>(url: string, method = 'GET', body?: unknown): Promise<T> {
  const headers: Record<string, string> = {
    Authorization: `Bearer ${getStoredToken()}`,
  }
  if (body !== undefined) headers['Content-Type'] = 'application/json'

  const res = await fetch(url, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  const text = await res.text()
  let data: any = null
  try {
    data = text ? JSON.parse(text) : null
  } catch {
    // Keep the server response text for the error message below.
  }
  if (!res.ok) {
    throw new Error(data?.error || text || 'Erreur de communication avec le serveur')
  }
  if (!data) throw new Error('Réponse vide du serveur')
  return data as T
}

export async function fetchMyExams(): Promise<ExamDTO[]> {
  const token = getStoredToken()
  const res = await fetch('/evalia/api/exams/my', {
    headers: {
      'Authorization': `Bearer ${token}`,
    },
  })
  if (!res.ok) {
    const text = await res.text()
    throw new Error(text || 'Erreur lors du chargement des examens')
  }
  return res.json()
}

export async function createExam(exam: ExamDTO): Promise<ExamDTO> {
  const token = getStoredToken()
  const res = await fetch('/evalia/api/exams', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Authorization': `Bearer ${token}`,
    },
    body: JSON.stringify(exam),
  })
  const text = await res.text()
  let data: any = null
  try {
    data = JSON.parse(text)
  } catch {}

  if (!res.ok) {
    throw new Error(data?.error || text || "Erreur lors de la création de l'examen")
  }
  return data
}

export async function deleteExam(examId: number): Promise<void> {
  const token = getStoredToken()
  const res = await fetch(`/evalia/api/exams/${examId}`, {
    method: 'DELETE',
    headers: {
      'Authorization': `Bearer ${token}`,
    },
  })
  if (!res.ok) {
    const text = await res.text()
    throw new Error(text || "Erreur lors de la suppression de l'examen")
  }
}

export function fetchAvailableExams(): Promise<ExamSummary[]> {
  return requestJson('/evalia/api/exams/available')
}

export function fetchStudentExam(examId: number, code = ""): Promise<ExamDTO> {
  return requestJson(`/evalia/api/exams/${examId}/start`, "POST", { code })
}

export function previewStudentExam(id: number): Promise<ExamDTO> {
  return requestJson('/evalia/api/exams/' + id + '/student')
}

export function saveProgress(id: number, sessionId: string, answers: number[][]) {
  return requestJson('/evalia/api/exams/' + id + '/progress', 'PUT', { sessionId, answers })
}

export function submitExamAttempt(examId: number, answers: number[][], sessionId?: string): Promise<ExamAttemptDTO> {
  return requestJson(`/evalia/api/exams/${examId}/attempts`, 'POST', { answers, sessionId })
}

export function fetchMyAttempts(): Promise<ExamAttemptDTO[]> {
  return requestJson('/evalia/api/exams/attempts/my')
}

export function fetchTeacherStudents(): Promise<TeacherStudentDTO[]> {
  return requestJson('/evalia/api/exams/students')
}

export function fetchTeacherGrades(): Promise<ExamAttemptDTO[]> {
  return requestJson('/evalia/api/exams/grades')
}

// ------------------------------------------------------------------
// Lot 2 — espace enseignant (édition, code d'accès, activation)
// Ajouts uniquement : les fonctions ci-dessus ne sont pas modifiées.
// ------------------------------------------------------------------

export function fetchExamByCode(code: string): Promise<ExamDTO> {
  return requestJson(`/evalia/api/exams/join/${encodeURIComponent(code)}`)
}

export function fetchExamById(examId: number): Promise<ExamDTO> {
  return requestJson(`/evalia/api/exams/${examId}`)
}

export function updateExam(examId: number, exam: ExamDTO): Promise<ExamDTO> {
  return requestJson(`/evalia/api/exams/${examId}`, 'PUT', exam)
}

/**
 * Régénère le code d'accès côté serveur.
 * Appel sans corps : le backend accepte tout Content-Type sur cette route.
 */
export function regenerateExamCode(examId: number): Promise<{ accessCode: string; accessEnabled: boolean }> {
  return requestJson(`/evalia/api/exams/${examId}/regenerate-code`, 'POST')
}

export function setExamAccess(examId: number, enabled: boolean): Promise<{ accessEnabled: boolean }> {
  return requestJson(`/evalia/api/exams/${examId}/access`, 'PATCH', { enabled })
}

export interface Statistics {
  exams: number
  students: number
  average: string
  active: number
  copies: number
}

export const fetchStatistics = () => requestJson<Statistics>('/evalia/api/exams/statistics')

export interface Assignment { email: string; program: string }

export const fetchAssignments = () => requestJson<Assignment[]>('/evalia/api/exams/programs')
export const saveAssignment = (data: Assignment) => requestJson<Assignment[]>('/evalia/api/exams/programs', 'PUT', data)
