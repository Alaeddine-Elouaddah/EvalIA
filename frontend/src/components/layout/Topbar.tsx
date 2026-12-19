import { useTeacherData } from '../../data/useTeacherData'
import { useNavigate } from 'react-router-dom'
import { AnimatePresence, m, useReducedMotion } from 'framer-motion'
import { useEffect, useRef, useState } from 'react'
import { Bell, ChevronDown, ChevronRight, Menu, Search, UserRound } from 'lucide-react'
import { Link, useLocation } from 'react-router-dom'
import type { User } from '../../types'

interface TopbarProps {
  user: User
  onOpenMobileMenu: () => void
}

const breadcrumbLabels: Record<string, string> = {
  dashboard: 'Tableau de bord',
  exams: 'Mes examens',
  create: 'Créer un examen',
  'ai-generator': 'Générateur IA',
  questions: 'Banque de questions',
  students: 'Étudiants',
  results: 'Résultats & notes',
  profile: 'Mon profil',
}

export function Topbar({ user, onOpenMobileMenu }: TopbarProps) {
  const { exams, results, students, questionBank } = useTeacherData()
  const navigate = useNavigate()
  const [query, setQuery] = useState('')
  const term = query.trim().toLocaleLowerCase('fr')
  const matches = term ? [
    ...exams.map(x => ['exams', x.title, x.subject]),
    ...students.map(x => ['students', x.name, x.email]),
    ...questionBank.map(x => ['questions', x.text, x.subject]),
    ...results.map(x => ['results', x.studentName, x.examTitle]),
  ].filter(([, name, extra]) => (name + ' ' + extra).toLocaleLowerCase('fr').includes(term)).slice(0, 8) : []
  const seenKey = 'evalia:seen:' + user.id
  const [seen, setSeen] = useState(() => {
    try { return Number(localStorage.getItem(seenKey) || 0) } catch { return 0 }
  })
  const unread = results.filter(r => Number(r.id) > seen).length
  const { pathname } = useLocation()
  const [notificationsOpen, setNotificationsOpen] = useState(false)
  const [profileOpen, setProfileOpen] = useState(false)
  const searchRef = useRef<HTMLInputElement>(null)
  const reduceMotion = useReducedMotion()
  const labels = pathname.split('/').filter(Boolean).slice(1).map((part) => breadcrumbLabels[part] ?? part)
  const currentLabel = labels.at(-1) ?? 'Tableau de bord'
  const initials = user.name.split(/\s+/).filter(Boolean).slice(0, 2).map((part) => part[0]).join('').toUpperCase()

  useEffect(() => {
    function focusSearch(event: KeyboardEvent) {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault()
        searchRef.current?.focus()
      }
      if (event.key === 'Escape') {
        setQuery('')
        setNotificationsOpen(false)
        setProfileOpen(false)
      }
    }
    window.addEventListener('keydown', focusSearch)
    return () => window.removeEventListener('keydown', focusSearch)
  }, [])

  function toggleNotifications() {
    setProfileOpen(false)
    setNotificationsOpen((open) => !open)
  }

  function toggleProfile() {
    setNotificationsOpen(false)
    setProfileOpen((open) => !open)
  }

  return (
    <header className="sticky top-0 z-30 border-b border-white/80 bg-white/75 shadow-[0_8px_24px_-22px_rgb(15_23_42_/_0.24)] backdrop-blur-2xl">
      <div className="flex min-h-[72px] items-center gap-3 px-4 sm:px-6 lg:px-10">
        <button
          type="button"
          onClick={onOpenMobileMenu}
          aria-label="Ouvrir le menu de navigation"
          className="inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border border-slate-200/80 bg-white/80 text-muted shadow-sm transition hover:border-sky-200 hover:bg-sky-50 hover:text-primary lg:hidden"
        >
          <Menu className="h-5 w-5" strokeWidth={1.75} />
        </button>

        <div className="hidden min-w-0 items-center gap-2 text-[13px] sm:flex">
          <Link to="/teacher/dashboard" className="font-semibold text-subtle transition hover:text-primary">Mon espace</Link>
          <ChevronRight className="h-4 w-4 text-slate-300" strokeWidth={1.75} aria-hidden="true" />
          <span className="truncate font-bold text-ink">{currentLabel}</span>
        </div>

        <div className="relative ml-auto min-w-0 flex-1 max-w-[340px]">
          <span className="sr-only">Rechercher dans EvalIA</span>
          <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-subtle" strokeWidth={1.75} aria-hidden="true" />
          <input
            ref={searchRef}
            aria-label="Rechercher dans EvalIA"
            value={query}
            onChange={event => setQuery(event.target.value)}
            onKeyDown={event => {
              if (event.key === 'Enter' && matches.length) {
                navigate('/teacher/' + matches[0][0] + '?q=' + encodeURIComponent(matches[0][1]))
                setQuery('')
              }
            }}
            type="search"
            placeholder="Rechercher dans l’espace…"
            className="h-11 w-full rounded-xl border border-slate-200/75 bg-white/65 pl-10 pr-16 text-[13px] text-ink outline-none transition-all placeholder:text-subtle hover:border-sky-200 focus:border-sky focus:bg-white focus:ring-4 focus:ring-sky-100"
          />
          <kbd className="pointer-events-none hidden md:block absolute right-2.5 top-1/2 -translate-y-1/2 rounded-md border border-slate-200 bg-slate-50 px-1.5 py-0.5 text-[10px] font-semibold text-slate-400">Ctrl K</kbd>
          {term && <div className="absolute right-0 top-full z-50 mt-1 max-h-80 w-[min(74vw,22rem)] overflow-auto rounded-xl border border-line bg-white p-2 shadow-lg">
            {!matches.length && <p className="p-2 text-sm">Aucun résultat</p>}
            {matches.map(([route, name, extra], i) => <Link key={i} className="block rounded-lg p-2 text-sm hover:bg-sky-50" onClick={() => setQuery('')} to={'/teacher/' + route + '?q=' + encodeURIComponent(name)}>
              <strong>{breadcrumbLabels[route]}</strong> · {name} · {extra}
            </Link>)}
          </div>}
        </div>

        <div className="relative">
          <button
            type="button"
            aria-label="Notifications"
            aria-expanded={notificationsOpen}
            onClick={() => {
              if (!notificationsOpen && unread) {
                const newest = results.reduce((n, r) => Math.max(n, Number(r.id)), seen)
                try { localStorage.setItem(seenKey, String(newest)) } catch { /* Session only. */ }
                setSeen(newest)
              }
              toggleNotifications()
            }}
            className="relative inline-flex h-11 w-11 items-center justify-center rounded-xl text-slate-500 transition hover:bg-sky-50 hover:text-primary focus-visible:outline focus-visible:outline-2 focus-visible:outline-primary"
          >
            <Bell className="h-[19px] w-[19px]" strokeWidth={1.75} />
            {unread > 0 && <span className="absolute right-[11px] top-[10px] h-2 w-2 rounded-full bg-primary ring-2 ring-white" aria-label="Notifications non lues" />}
          </button>
          <AnimatePresence>
            {notificationsOpen && (
              <m.div
                initial={reduceMotion ? false : { opacity: 0, y: 6, scale: 0.98 }}
                animate={{ opacity: 1, y: 0, scale: 1 }}
                exit={{ opacity: 0, y: 4, scale: 0.98 }}
                transition={{ duration: reduceMotion ? 0 : 0.16 }}
                className="absolute right-0 top-[calc(100%+10px)] z-50 w-[min(20rem,calc(100vw-2rem))] rounded-2xl border border-white/80 bg-white/95 p-4 shadow-panel backdrop-blur-xl"
              >
                <div className="flex items-center justify-between">
                  <p className="text-sm font-bold text-ink">Notifications</p>
                  <span className="rounded-full bg-primary-50 px-2 py-1 text-[10px] font-bold text-primary">{unread} non lues</span>
                </div>
                <div className="mt-3 space-y-3">
                  {results.length === 0 && <p>Aucune copie reçue</p>}
                  {results.slice(0, 5).map(r => <Link key={r.id} onClick={toggleNotifications}
                    to={'/teacher/results?q=' + encodeURIComponent(r.studentName)}
                    className="block rounded-xl bg-sky-50 p-3 text-xs">
                    {r.studentName} a rendu {r.examTitle} · {r.submittedAt?.slice(0, 16)}
                  </Link>)}
                </div>
              </m.div>
            )}
          </AnimatePresence>
        </div>

        <div className="hidden h-8 w-px bg-slate-200 sm:block" />
        <div className="relative">
          <button
            type="button"
            onClick={toggleProfile}
            aria-label={`Ouvrir le menu du profil de ${user.name}`}
            aria-expanded={profileOpen}
            className="flex min-h-11 items-center gap-2 rounded-xl p-1 pr-1.5 transition hover:bg-sky-50 focus-visible:outline focus-visible:outline-2 focus-visible:outline-primary"
          >
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-gradient-to-br from-primary-100 to-sky-100 text-xs font-bold text-primary ring-1 ring-inset ring-white">
              {initials}
            </span>
            <ChevronDown className={`hidden h-3.5 w-3.5 text-subtle transition-transform sm:block ${profileOpen ? 'rotate-180' : ''}`} aria-hidden="true" />
          </button>
          <AnimatePresence>
            {profileOpen && (
              <m.div
                initial={reduceMotion ? false : { opacity: 0, y: 6, scale: 0.98 }}
                animate={{ opacity: 1, y: 0, scale: 1 }}
                exit={{ opacity: 0, y: 4, scale: 0.98 }}
                transition={{ duration: reduceMotion ? 0 : 0.16 }}
                className="absolute right-0 top-[calc(100%+10px)] z-50 w-56 rounded-2xl border border-white/80 bg-white/95 p-2 shadow-panel backdrop-blur-xl"
              >
                <div className="border-b border-slate-100 px-3 py-2.5">
                  <p className="truncate text-sm font-bold text-ink">{user.name}</p>
                  <p className="mt-0.5 text-xs text-subtle">Professeur</p>
                </div>
                <Link to="/teacher/profile" onClick={() => setProfileOpen(false)} className="mt-1 flex min-h-10 items-center gap-2 rounded-xl px-3 text-sm font-semibold text-muted transition hover:bg-sky-50 hover:text-primary">
                  <UserRound className="h-4 w-4" strokeWidth={1.75} aria-hidden="true" />
                  Mon profil
                </Link>
              </m.div>
            )}
          </AnimatePresence>
        </div>
      </div>
    </header>
  )
}
