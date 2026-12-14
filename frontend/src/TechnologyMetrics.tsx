import { useEffect, useState } from 'react'
import { api } from './api'

interface RequestWindow {
  requests: number
  errors: number
  p50Ms: number | null
  p95Ms: number | null
}

interface Metrics {
  lastHour: RequestWindow
  lastDay: RequestWindow
  telemetry: { readingsLastHour: number, lagP95Ms: number | null, staleBikes: number, staleAfterMinutes: number }
  slos: { id: string, target: string, value: number | null, unit: string, samples: number, met: boolean | null }[]
}

function millis(value: number | null): string {
  return value === null ? 'no data' : `${value} ms`
}

function inWords(window: RequestWindow): string {
  return `${window.requests} requests, ${window.errors} failed; half within ${millis(window.p50Ms)}, 95% within ${millis(window.p95Ms)}`
}

/** SCRUM-85: the service against its objectives in the last hour, as the platform measured it. */
export default function TechnologyMetrics() {
  const [metrics, setMetrics] = useState<Metrics | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let active = true
    api<Metrics>('/api/kpis/technology')
      .then((loaded) => active && setMetrics(loaded))
      .catch((e: Error) => active && setError(e.message))
    return () => {
      active = false
    }
  }, [])

  return (
    <section className="panel" aria-labelledby="technology-heading">
      <div className="panel-head"><h2 id="technology-heading">Service objectives</h2><span>Last hour</span></div>
      {error && <p className="alert" role="alert">The service objectives were not loaded: {error}</p>}
      {!metrics && !error && <p className="status" role="status">Loading the service objectives…</p>}
      {metrics && (
        <>
          <div className="table-wrap">
            <table aria-labelledby="technology-heading">
              <thead>
                <tr>
                  <th scope="col">Objective</th>
                  <th scope="col">Target</th>
                  <th scope="col">Measured</th>
                  <th scope="col">Samples</th>
                  <th scope="col">Result</th>
                </tr>
              </thead>
              <tbody>
                {metrics.slos.map((slo) => (
                  <tr key={slo.id}>
                    <td>{slo.id}</td>
                    <td>{slo.target}</td>
                    <td>{slo.value === null ? 'no data' : `${slo.value} ${slo.unit}`}</td>
                    <td>{slo.samples}</td>
                    <td>
                      <span className={slo.met === false ? 'state state-danger' : 'state'}>
                        {slo.met === null ? 'no data' : slo.met ? 'met' : 'not met'}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <dl className="kv section-body">
            <dt>Last hour</dt>
            <dd>{inWords(metrics.lastHour)}</dd>
            <dt>Last day</dt>
            <dd>{inWords(metrics.lastDay)}</dd>
            <dt>Telemetry</dt>
            <dd>
              {metrics.telemetry.readingsLastHour} readings, 95% within {millis(metrics.telemetry.lagP95Ms)};{' '}
              {metrics.telemetry.staleBikes} bikes silent for {metrics.telemetry.staleAfterMinutes} minutes or more
            </dd>
          </dl>
        </>
      )}
    </section>
  )
}
