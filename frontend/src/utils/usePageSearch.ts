import { useSearchParams } from 'react-router-dom'

export function usePageSearch(): [string, (value: string) => void] {
  const [params, setParams] = useSearchParams()
  return [params.get('q') ?? '', value => {
    const next = new URLSearchParams(params)
    if (value) next.set('q', value)
    else next.delete('q')
    setParams(next, { replace: true })
  }]
}
