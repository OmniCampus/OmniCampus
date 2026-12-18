import { FormEvent, useCallback, useEffect, useRef, useState } from 'react'
import { api } from './api'
import Layout from './Layout'
import PaymentCardForm from './PaymentCardForm'

interface Plan {
  id: string
  planType: string
  bikeId: string
  frameNumber: string
  startDate: string
  endDate: string
  price: number
  depositAmount: number
  depositStatus: string
  status: string
  canRenew?: boolean
}

interface WaitingRequest {
  id: string
  planType: string
  bikeType: string
  status: string
  requestedAt: string
  priorityTier: number
  position: number | null
  offeredBikeId: string | null
  offerExpiresAt: string | null
}

interface SubscribeResponse {
  outcome: 'PENDING_PAYMENT' | 'WAITING'
  plan: Plan | null
  waitingRequest: WaitingRequest | null
}

const PLAN_TYPES = [
  { value: 'MONTH', label: 'Month' },
  { value: 'SEMESTER', label: 'Semester' },
  { value: 'YEAR', label: 'Year' },
]

const BIKE_TYPES = [
  { value: 'E_BIKE', label: 'E-bike' },
  { value: 'CARGO_BIKE', label: 'Cargo bike' },
  { value: 'ADAPTED_BIKE', label: 'Adapted bike' },
]

function money(amount: number): string {
  return `${Number(amount).toFixed(2)} EUR`
}

function typeLabel(type: string): string {
  return BIKE_TYPES.find((option) => option.value === type)?.label ?? type.toLowerCase().replace(/_/g, '-')
}

function planStatus(status: string): string {
  return status.toLowerCase().replace(/_/g, ' ')
}

function when(instant: string): string {
  return new Date(instant).toLocaleString('en-GB', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Lisbon',
  })
}

export default function PlanPage() {
  const [plans, setPlans] = useState<Plan[]>([])
  const [waiting, setWaiting] = useState<WaitingRequest[]>([])
  const [planType, setPlanType] = useState('SEMESTER')
  const [bikeType, setBikeType] = useState('E_BIKE')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [subscribing, setSubscribing] = useState(false)
  const [busy, setBusy] = useState<string | null>(null)
  const [cardSaved, setCardSaved] = useState<string | null>(null)
  const [payingPlan, setPayingPlan] = useState<Plan | null>(null)
  const [offerToAccept, setOfferToAccept] = useState<WaitingRequest | null>(null)
  const [planToClose, setPlanToClose] = useState<Plan | null>(null)
  const version = useRef(0)

  const load = useCallback(async () => {
    const startedAt = version.current
    try {
      const [loadedPlans, loadedWaiting] = await Promise.all([
        api<Plan[]>('/api/plans'),
        api<WaitingRequest[]>('/api/waiting-list-requests'),
      ])
      if (version.current === startedAt) {
        setPlans(loadedPlans)
        setWaiting(loadedWaiting)
        setError(null)
      }
    } catch (e) {
      if (version.current === startedAt) {
        setError((e as Error).message)
      }
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  async function saveCard(cardToken: string) {
    await api('/api/me/payment-card', {
      method: 'PUT',
      body: JSON.stringify({ cardToken }),
    })
    setCardSaved('Payment card saved.')
  }

  async function payPlanWithCard(plan: Plan, cardToken: string) {
    version.current += 1
    setBusy(`pay-${plan.id}`)
    try {
      await api('/api/me/payment-card', {
        method: 'PUT',
        body: JSON.stringify({ cardToken }),
      })
      const updated = await api<Plan>(`/api/plans/${plan.id}/payment`, { method: 'POST' })
      setPlans((current) => current.map((item) => item.id === plan.id ? updated : item))
      setPayingPlan(null)
    } finally {
      setBusy(null)
    }
  }

  async function renewPlan(plan: Plan) {
    version.current += 1
    setBusy(`renew-${plan.id}`)
    setError(null)
    try {
      const updated = await api<Plan>(`/api/plans/${plan.id}/renewal`, { method: 'POST' })
      setPlans((current) => current.map((item) => item.id === plan.id ? updated : item))
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(null)
    }
  }

  async function closePlan(plan: Plan) {
    version.current += 1
    setBusy(`close-${plan.id}`)
    setError(null)
    try {
      const updated = await api<Plan>(`/api/plans/${plan.id}/close`, { method: 'POST' })
      setPlans((current) => current.map((item) => item.id === plan.id ? updated : item))
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(null)
      setPlanToClose(null)
    }
  }

  function applyAccepted(request: WaitingRequest, plan: Plan) {
    setWaiting((current) => current.filter((item) => item.id !== request.id))
    setPlans((current) => [plan, ...current.filter((item) => item.id !== plan.id)])
  }

  async function acceptOffer(request: WaitingRequest) {
    version.current += 1
    setBusy(`accept-${request.id}`)
    setError(null)
    try {
      const plan = await api<Plan>(`/api/offers/${request.id}/accept`, { method: 'POST' })
      applyAccepted(request, plan)
    } catch (e) {
      const message = (e as Error).message
      if (message === 'no payment card registered') {
        setOfferToAccept(request)
      } else {
        setError(message)
      }
    } finally {
      setBusy(null)
    }
  }

  async function acceptOfferWithCard(request: WaitingRequest, cardToken: string) {
    version.current += 1
    await api('/api/me/payment-card', {
      method: 'PUT',
      body: JSON.stringify({ cardToken }),
    })
    const plan = await api<Plan>(`/api/offers/${request.id}/accept`, { method: 'POST' })
    applyAccepted(request, plan)
    setOfferToAccept(null)
  }

  async function declineOffer(request: WaitingRequest) {
    version.current += 1
    setBusy(`decline-${request.id}`)
    setError(null)
    try {
      await api(`/api/offers/${request.id}/decline`, { method: 'POST' })
      setWaiting((current) => current.filter((item) => item.id !== request.id))
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(null)
    }
  }

  async function leaveList(request: WaitingRequest) {
    version.current += 1
    setBusy(`leave-${request.id}`)
    setError(null)
    try {
      await api(`/api/waiting-list-requests/${request.id}/withdraw`, { method: 'POST' })
      setWaiting((current) => current.map((item) => item.id === request.id
        ? { ...item, status: 'WITHDRAWN', position: null, offeredBikeId: null, offerExpiresAt: null } : item))
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(null)
    }
  }

  async function subscribe(event: FormEvent) {
    event.preventDefault()
    version.current += 1
    setSubscribing(true)
    setError(null)
    try {
      const response = await api<SubscribeResponse>('/api/plans', {
        method: 'POST',
        body: JSON.stringify({ planType, bikeType }),
      })
      if (response.plan) {
        setPlans((current) => [response.plan as Plan, ...current.filter((plan) => plan.id !== response.plan?.id)])
      }
      if (response.waitingRequest) {
        setWaiting((current) => [
          response.waitingRequest as WaitingRequest,
          ...current.filter((request) => request.id !== response.waitingRequest?.id),
        ])
      }
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setSubscribing(false)
    }
  }

  return (
    <Layout title="Plans">
      <header className="page-head">
        <div>
          <h1>Plans and waiting list</h1>
          <p className="lede">Keep a bike for a month, a semester or a year. When no bike is free, join the priority waiting list.</p>
        </div>
      </header>

      {error && <p className="alert" role="alert">Error: {error}</p>}
      {loading && <p className="status" role="status">Loading your plans…</p>}

      <div className="plans-layout">
        <div className="stack">
          <section className="panel" aria-labelledby="subscribe-heading">
            <div className="panel-head"><h2 id="subscribe-heading">Subscribe</h2><span>Campus fleet</span></div>
            <div className="section-body">
              <form className="form-grid" onSubmit={subscribe}>
                <div className="field">
                  <label htmlFor="plan-type">Plan</label>
                  <select id="plan-type" value={planType} onChange={(e) => setPlanType(e.target.value)}>
                    {PLAN_TYPES.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
                  </select>
                </div>
                <div className="field">
                  <label htmlFor="bike-type">Bike type</label>
                  <select id="bike-type" value={bikeType} onChange={(e) => setBikeType(e.target.value)}>
                    {BIKE_TYPES.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
                  </select>
                </div>
                <p className="fine">A refundable deposit is held when the plan is paid; what is left of it goes back after the operator inspects the returned bike. An active plan or a waiting-list request is allowed one at a time.</p>
                <button className="btn btn-primary" type="submit" disabled={subscribing}>
                  {subscribing ? 'Subscribing…' : 'Subscribe'}
                </button>
              </form>
            </div>
          </section>

          <section className="panel" aria-labelledby="payment-card-heading">
            <div className="panel-head"><h2 id="payment-card-heading">Payment card</h2><span>Stripe test mode</span></div>
            <div className="section-body">
              <p className="fine">Save a card before subscribing to a plan. The card is stored with Stripe, never as a card number in OmniCampus.</p>
              {cardSaved && <p className="notice" role="status">{cardSaved}</p>}
              <PaymentCardForm submitLabel="Save card" busyLabel="Saving…" onCard={saveCard} />
            </div>
          </section>
        </div>

        <div className="stack">
          <section className="panel" aria-labelledby="plans-heading">
            <div className="panel-head"><h2 id="plans-heading">My plans</h2><span>{plans.length}</span></div>
            {!loading && !error && plans.length === 0 && (
              <p className="empty">You have no plan.</p>
            )}
            {plans.length > 0 && (
              <div className="table-wrap">
                <table aria-labelledby="plans-heading">
                  <thead>
                    <tr>
                      <th scope="col">Plan</th>
                      <th scope="col">Bike</th>
                      <th scope="col">Dates</th>
                      <th scope="col">Price</th>
                      <th scope="col">Deposit</th>
                      <th scope="col">Status</th>
                      <th scope="col">Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {plans.map((plan) => (
                      <tr key={plan.id}>
                        <td>{plan.planType}</td>
                        <td>{plan.frameNumber}</td>
                        <td>{plan.startDate} → {plan.endDate}</td>
                        <td>{money(plan.price)}</td>
                        <td>{money(plan.depositAmount)} <span className="state state-empty">{plan.depositStatus}</span></td>
                        <td><span className={plan.status === 'ACTIVE' ? 'state' : 'state state-warn'}>{planStatus(plan.status)}</span></td>
                        <td className="row-actions">
                          {plan.status === 'PENDING_PAYMENT' && (
                            <button className="btn btn-primary" type="button" disabled={busy === `pay-${plan.id}`}
                              onClick={() => setPayingPlan(plan)}>
                              Pay {money(plan.price)} and {money(plan.depositAmount)} deposit
                            </button>
                          )}
                          {plan.status === 'ACTIVE' && plan.canRenew && (
                            <button className="btn btn-ghost" type="button" disabled={busy === `renew-${plan.id}`}
                              onClick={() => renewPlan(plan)}>
                              Renew for another period
                            </button>
                          )}
                          {plan.status === 'ACTIVE' && (
                            <button className="btn btn-ghost" type="button"
                              onClick={() => setPlanToClose(plan)}>
                              Close the plan
                            </button>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>

          <section className="panel" aria-labelledby="waiting-heading">
            <div className="panel-head"><h2 id="waiting-heading">My waiting lists</h2><span>{waiting.length}</span></div>
            {!loading && !error && waiting.length === 0 && (
              <p className="empty">You are not on a waiting list.</p>
            )}
            {waiting.length > 0 && (
              <div className="table-wrap">
                <table aria-labelledby="waiting-heading">
                  <thead>
                    <tr>
                      <th scope="col">Plan</th>
                      <th scope="col">Bike type</th>
                      <th scope="col">Status</th>
                      <th scope="col">Position</th>
                      <th scope="col">Tier</th>
                      <th scope="col">Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {waiting.map((request) => (
                      <tr key={request.id}>
                        <td>{request.planType}</td>
                        <td>{typeLabel(request.bikeType)}</td>
                        <td><span className="state state-warn">{request.status.toLowerCase()}</span></td>
                        <td>{request.position === null ? '—' : `position ${request.position}`}</td>
                        <td>tier {request.priorityTier}</td>
                        <td className="row-actions">
                          {request.status === 'WAITING' && (
                            <button className="btn btn-ghost" type="button" disabled={busy === `leave-${request.id}`}
                              onClick={() => leaveList(request)}>Leave the waiting list</button>
                          )}
                          {request.status === 'OFFERED' && (
                            <div className="actions">
                              <button className="btn btn-primary" type="button" disabled={busy === `accept-${request.id}`}
                                onClick={() => acceptOffer(request)}>Accept</button>
                              <button className="btn btn-ghost" type="button" disabled={busy === `decline-${request.id}`}
                                onClick={() => declineOffer(request)}>Decline</button>
                            </div>
                          )}
                          {request.status !== 'WAITING' && request.status !== 'OFFERED' && (
                            <span className="state state-empty">No action</span>
                          )}
                          {request.offerExpiresAt && <span className="offer-deadline">Offer expires {when(request.offerExpiresAt)}</span>}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </div>
      </div>

      {payingPlan && (
        <div className="modal-backdrop">
          <section className="panel payment-modal" role="dialog" aria-modal="true" aria-labelledby="pay-plan-heading">
            <div className="panel-head"><h2 id="pay-plan-heading">Pay for your plan</h2><span>Stripe test mode</span></div>
            <div className="section-body">
              <p className="notice">
                Pay {money(payingPlan.price)} and a {money(payingPlan.depositAmount)} refundable deposit for the
                {' '}{payingPlan.planType.toLowerCase()} plan on {payingPlan.frameNumber}.
              </p>
              <PaymentCardForm
                submitLabel={`Pay ${money(payingPlan.price)} and ${money(payingPlan.depositAmount)} deposit`}
                busyLabel="Paying…"
                onCard={(cardToken) => payPlanWithCard(payingPlan, cardToken)}
                onCancel={() => setPayingPlan(null)}
              />
            </div>
          </section>
        </div>
      )}

      {offerToAccept && (
        <div className="modal-backdrop">
          <section className="panel payment-modal" role="dialog" aria-modal="true" aria-labelledby="accept-offer-heading">
            <div className="panel-head"><h2 id="accept-offer-heading">Payment card needed</h2><span>Stripe test mode</span></div>
            <div className="section-body">
              <p className="notice">Save a card with Stripe to accept the offered {offerToAccept.bikeType.toLowerCase()} plan.</p>
              <PaymentCardForm
                submitLabel="Save card and accept"
                busyLabel="Saving…"
                onCard={(cardToken) => acceptOfferWithCard(offerToAccept, cardToken)}
                onCancel={() => setOfferToAccept(null)}
              />
            </div>
          </section>
        </div>
      )}

      {planToClose && (
        <div className="modal-backdrop">
          <section className="panel payment-modal" role="dialog" aria-modal="true" aria-labelledby="close-plan-heading">
            <div className="panel-head"><h2 id="close-plan-heading">Close this plan?</h2><span>{planToClose.frameNumber}</span></div>
            <div className="section-body">
              <p className="notice">
                Closing the plan ends it now, starts the deposit return and cannot be undone. The plan price is not
                refunded. The deposit is not returned immediately: the operator inspects the returned bike first, and
                any damage or late-return fines are taken from the deposit; what is left is returned to you.
              </p>
              <div className="actions">
                <button className="btn btn-primary" type="button" disabled={busy === `close-${planToClose.id}`}
                  onClick={() => { void closePlan(planToClose) }}>
                  {busy === `close-${planToClose.id}` ? 'Closing…' : 'Close the plan now'}
                </button>
                <button className="btn btn-ghost" type="button" disabled={busy === `close-${planToClose.id}`}
                  onClick={() => setPlanToClose(null)}>
                  Keep the plan
                </button>
              </div>
            </div>
          </section>
        </div>
      )}
    </Layout>
  )
}
