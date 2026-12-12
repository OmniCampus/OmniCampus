import { useEffect, useState } from 'react'

type Theme = 'light' | 'dark'

const STORAGE_KEY = 'oc-theme'

function initialTheme(): Theme {
  try {
    const saved = localStorage.getItem(STORAGE_KEY)
    if (saved === 'light' || saved === 'dark') {
      return saved
    }
  } catch {
    // Storage can be unavailable; the theme still works for this page.
  }
  if (typeof window.matchMedia === 'function' && window.matchMedia('(prefers-color-scheme: dark)').matches) {
    return 'dark'
  }
  return 'light'
}

/** The one light/dark control: it owns the <html data-theme> attribute and remembers the choice. */
export default function ThemeToggle() {
  const [theme, setTheme] = useState<Theme>(initialTheme)

  useEffect(() => {
    document.documentElement.dataset.theme = theme
    try {
      localStorage.setItem(STORAGE_KEY, theme)
    } catch {
      // A private-mode storage failure must not break the page.
    }
  }, [theme])

  return (
    <div className="theme-switch" role="group" aria-label="Colour theme">
      <button type="button" data-theme-set="light" aria-pressed={theme === 'light'} onClick={() => setTheme('light')}>Light</button>
      <button type="button" data-theme-set="dark" aria-pressed={theme === 'dark'} onClick={() => setTheme('dark')}>Dark</button>
    </div>
  )
}
