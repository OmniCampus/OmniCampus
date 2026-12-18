import React from 'react'
import ReactDOM from 'react-dom/client'
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom'
import ActivityPage from './ActivityPage'
import HomePage from './HomePage'
import LoginPage from './LoginPage'
import MapPage from './MapPage'
import OperatorDashboardPage from './OperatorDashboardPage'
import OperatorFleetPage from './OperatorFleetPage'
import OperatorRelocationsPage from './OperatorRelocationsPage'
import OperatorTicketsPage from './OperatorTicketsPage'
import WorkListPage from './WorkListPage'
import ClientKpisPage from './ClientKpisPage'
import ClientRulesPage from './ClientRulesPage'
import ClientClaimsPage from './ClientClaimsPage'
import ClientContestsPage from './ClientContestsPage'
import PlanPage from './PlanPage'
import ProblemsPage from './ProblemsPage'
import ProfilePage from './ProfilePage'
import RegisterPage from './RegisterPage'
import RequireRole from './RequireRole'
import TerminalDetails from './TerminalDetails'
import './styles.css'

const END_USER = ['END_USER']
const OPERATOR_ADMIN = ['OPERATOR', 'ADMIN']

// Spring forwards these paths to index.html (SpaController); keep both lists in sync.
ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <BrowserRouter>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route path="/map" element={<MapPage />} />
        <Route path="/plans" element={<RequireRole roles={END_USER}><PlanPage /></RequireRole>} />
        <Route path="/operator/dashboard"
          element={<RequireRole roles={['OPERATOR', 'TECHNICIAN', 'ADMIN']}><OperatorDashboardPage /></RequireRole>} />
        <Route path="/operator/fleet"
          element={<RequireRole roles={OPERATOR_ADMIN}><OperatorFleetPage /></RequireRole>} />
        <Route path="/operator/relocations"
          element={<RequireRole roles={OPERATOR_ADMIN}><OperatorRelocationsPage /></RequireRole>} />
        <Route path="/operator/tickets"
          element={<RequireRole roles={OPERATOR_ADMIN}><OperatorTicketsPage /></RequireRole>} />
        <Route path="/technician/work-list"
          element={<RequireRole roles={['TECHNICIAN']}><WorkListPage /></RequireRole>} />
        <Route path="/client/kpis"
          element={<RequireRole roles={['CLIENT_MANAGER', 'ADMIN']}><ClientKpisPage /></RequireRole>} />
        <Route path="/client/rules"
          element={<RequireRole roles={['CLIENT_MANAGER']}><ClientRulesPage /></RequireRole>} />
        <Route path="/client/claims"
          element={<RequireRole roles={['CLIENT_MANAGER']}><ClientClaimsPage /></RequireRole>} />
        <Route path="/client/contests"
          element={<RequireRole roles={['CLIENT_MANAGER']}><ClientContestsPage /></RequireRole>} />
        <Route path="/profile" element={<RequireRole roles={END_USER}><ProfilePage /></RequireRole>} />
        <Route path="/activity" element={<RequireRole roles={END_USER}><ActivityPage /></RequireRole>} />
        <Route path="/problems" element={<RequireRole roles={END_USER}><ProblemsPage /></RequireRole>} />
        <Route path="/terminals/:id" element={<TerminalDetails />} />
        <Route path="/home/:role" element={<HomePage />} />
        <Route path="*" element={<Navigate to="/login" replace />} />
      </Routes>
    </BrowserRouter>
  </React.StrictMode>
)
