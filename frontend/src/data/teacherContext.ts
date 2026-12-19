import { createContext } from 'react'
import type { BankQuestion, TeacherResult, TeacherStudent, TeacherExam, TeacherQuestion } from '../types/teacher'
import type { TeacherExamDraft, TeacherExamInput } from './examAdapter'

export interface TeacherDataContextValue {
  statistics: import('../api/exam').Statistics | null
  exams: TeacherExam[]
  students: TeacherStudent[]
  results: TeacherResult[]
  questionBank: BankQuestion[]
  pendingQuestions: TeacherQuestion[]
  saveExam: (exam: TeacherExamInput) => Promise<TeacherExam>
  publishExam: (exam: TeacherExamDraft) => Promise<TeacherExam>
  deleteExam: (id: string) => Promise<void>
  duplicateExam: (id: string) => Promise<void>
  regenerateExamCode: (id: string) => Promise<string>
  setAccessEnabled: (id: string, enabled: boolean) => Promise<void>
  setPendingQuestions: (questions: TeacherQuestion[]) => void
}

export const TeacherDataContext = createContext<TeacherDataContextValue | null>(null)
