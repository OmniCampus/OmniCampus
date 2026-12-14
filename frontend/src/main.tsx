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
import TerminalDetails from './TerminalDetails'
import './styles.css'

// Spring forwards these paths to index.html (SpaController); keep both lists in sync.
ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <BrowserRouter>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route path="/map" element={<MapPage />} />
        <Route path="/plans" element={<PlanPage />} />
        <Route path="/operator/dashboard" element={<OperatorDashboardPage />} />
        <Route path="/operator/fleet" element={<OperatorFleetPage />} />
        <Route path="/operator/relocations" element={<OperatorRelocationsPage />} />
        <Route path="/operator/tickets" element={<OperatorTicketsPage />} />
        <Route path="/technician/work-list" element={<WorkListPage />} />
        <Route path="/client/kpis" element={<ClientKpisPage />} />
        <Route path="/client/rules" element={<ClientRulesPage />} />
        <Route path="/client/claims" element={<ClientClaimsPage />} />
        <Route path="/client/contests" element={<ClientContestsPage />} />
        <Route path="/profile" element={<ProfilePage />} />
        <Route path="/activity" element={<ActivityPage />} />
        <Route path="/problems" element={<ProblemsPage />} />
        <Route path="/terminals/:id" element={<TerminalDetails />} />
        <Route path="/home/:role" element={<HomePage />} />
        <Route path="*" element={<Navigate to="/login" replace />} />
      </Routes>
    </BrowserRouter>
  </React.StrictMode>
)
