import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MemoryRouter } from 'react-router-dom'
import NearestSearch from './NearestSearch'

const mocks = vi.hoisted(() => ({ api: vi.fn() }))

vi.mock('./api', () => ({ api: mocks.api }))

const TERMINALS = [
  { id: 'lib', name: 'Library' },
  { id: 'rec', name: 'Rectory' },
]

const NEAREST = [
  { id: 'rec', name: 'Rectory', distanceMeters: 0, availableBikes: 0, freeDocks: 4 },
  { id: 'lib', name: 'Library', distanceMeters: 320, availableBikes: 2, freeDocks: 10 },
]

function renderSearch() {
  return render(
    <MemoryRouter>
      <NearestSearch terminals={TERMINALS} />
    </MemoryRouter>,
  )
}

function locate(result: { coords: { latitude: number; longitude: number } } | 'denied') {
  Object.defineProperty(navigator, 'geolocation', {
    configurable: true,
    value: {
      getCurrentPosition: (ok: PositionCallback, fail: PositionErrorCallback) =>
        result === 'denied' ? fail({ code: 1 } as GeolocationPositionError) : ok(result as GeolocationPosition),
    },
  })
}

describe('NearestSearch (US-04)', () => {
  beforeEach(() => {
    mocks.api.mockReset()
  })

  afterEach(() => {
    cleanup()
  })

  it('looks from a chosen terminal for a bike of a type and lists the answer nearest first', async () => {
    mocks.api.mockResolvedValue(NEAREST)
    renderSearch()

    fireEvent.change(screen.getByLabelText('Looking for'), { target: { value: 'E_BIKE' } })
    fireEvent.change(screen.getByLabelText('Starting from'), { target: { value: 'rec' } })
    fireEvent.click(screen.getByRole('button', { name: 'Find the nearest' }))

    const items = await screen.findAllByRole('listitem')
    expect(mocks.api).toHaveBeenCalledWith('/api/terminals/nearest?from=rec&need=BIKE&type=E_BIKE&limit=5')
    expect(items.map((item) => item.textContent)).toEqual([
      'Rectory — 0 m — 0 bikes, 4 free docks',
      'Library — 320 m — 2 bikes, 10 free docks',
    ])
    expect(screen.getByRole('link', { name: 'Library' })).toHaveAttribute('href', '/terminals/lib')
  })

  it('uses singular words for one bike and one free dock', async () => {
    mocks.api.mockResolvedValue([
      { id: 'lib', name: 'Library', distanceMeters: 10, availableBikes: 1, freeDocks: 1 },
    ])
    renderSearch()

    fireEvent.change(screen.getByLabelText('Starting from'), { target: { value: 'lib' } })
    fireEvent.click(screen.getByRole('button', { name: 'Find the nearest' }))

    const item = await screen.findByRole('listitem')
    expect(item).toHaveTextContent('Library — 10 m — 1 bike, 1 free dock')
  })

  it('looks from my location for a free dock when I share it', async () => {
    mocks.api.mockResolvedValue(NEAREST)
    locate({ coords: { latitude: 40.63, longitude: -8.65 } })
    renderSearch()

    fireEvent.change(screen.getByLabelText('Looking for'), { target: { value: 'DOCK' } })
    fireEvent.click(screen.getByRole('button', { name: 'Find the nearest' }))

    await waitFor(() => expect(mocks.api)
      .toHaveBeenCalledWith('/api/terminals/nearest?latitude=40.63&longitude=-8.65&need=DOCK&limit=5'))
  })

  it('asks for a starting terminal when the location is not shared', async () => {
    locate('denied')
    renderSearch()

    fireEvent.click(screen.getByRole('button', { name: 'Find the nearest' }))

    expect(await screen.findByRole('alert'))
      .toHaveTextContent('Your location is not shared: choose a starting terminal.')
    expect(mocks.api).not.toHaveBeenCalled()
  })

  it('shows the error of the server', async () => {
    mocks.api.mockRejectedValue(new Error('terminal not found'))
    renderSearch()

    fireEvent.change(screen.getByLabelText('Starting from'), { target: { value: 'lib' } })
    fireEvent.click(screen.getByRole('button', { name: 'Find the nearest' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Error: terminal not found')
  })
})
