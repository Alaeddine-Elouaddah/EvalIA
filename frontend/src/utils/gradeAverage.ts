// Scores come from percentages stored to two decimal places.
// Round once after aggregating, matching PostgreSQL round(avg(score)/5, 1).
export function gradeAverage(rows: { score: number | null }[]) {
  const scores = rows.flatMap(r => r.score == null ? [] : [Math.round(r.score * 500)])
  if (!scores.length) return null
  return Math.round(scores.reduce((sum, value) => sum + value, 0) / (50 * scores.length)) / 10
}
