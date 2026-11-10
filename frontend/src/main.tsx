import React, { useEffect, useState } from 'react'
import ReactDOM from 'react-dom/client'

interface HealthResponse {
  status: string
  message: string
}

function App() {
  const [data, setData] = useState<HealthResponse | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    fetch('/api/health')
      .then((res) => {
        if (!res.ok) {
          throw new Error(`HTTP error! status: ${res.status}`)
        }
        return res.json()
      })
      .then((json) => setData(json))
      .catch((err) => setError(err.message))
  }, [])

  return (
    <div style={{ fontFamily: 'sans-serif', padding: '2rem' }}>
      <h1>OmniCampus Walking Skeleton</h1>
      <p>Frontend is connected and functional.</p>
      {error && <p style={{ color: 'red' }}>Error connecting to API: {error}</p>}
      {data && (
        <div style={{ background: '#f0f4f8', padding: '1rem', borderRadius: '4px' }}>
          <strong>Backend status:</strong> {data.status} <br />
          <strong>Message:</strong> {data.message}
        </div>
      )}
    </div>
  )
}

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>
)
