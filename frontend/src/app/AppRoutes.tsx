import { lazy } from 'react'
import { Navigate, Route, Routes } from 'react-router'
import { AppLayout } from '@/components/layout/AppLayout.tsx'
import { AuthWatcher } from '@/components/layout/AuthWatcher.tsx'
import { RequireAuth } from '@/components/layout/RequireAuth.tsx'
import LoginPage from '@/features/auth/pages/LoginPage.tsx'
import NotFoundPage from '@/features/errors/pages/NotFoundPage.tsx'
import PrivacyPage from '@/features/legal/pages/PrivacyPage.tsx'

// Écrans connectés chargés à la demande (Recharts n'est téléchargé qu'avec le tableau de bord).
const DashboardPage = lazy(() => import('@/features/dashboard/pages/DashboardPage.tsx'))
const NotesPage = lazy(() => import('@/features/notes/pages/NotesPage.tsx'))
const ResourceDetailPage = lazy(() => import('@/features/notes/pages/ResourceDetailPage.tsx'))
const SemestersPage = lazy(() => import('@/features/semesters/pages/SemestersPage.tsx'))
const SettingsPage = lazy(() => import('@/features/settings/pages/SettingsPage.tsx'))
const UeDetailPage = lazy(() => import('@/features/ues/pages/UeDetailPage.tsx'))
const UesPage = lazy(() => import('@/features/ues/pages/UesPage.tsx'))

export function AppRoutes() {
  return (
    <>
      <AuthWatcher />
      <Routes>
        <Route path="/connexion" element={<LoginPage />} />
        <Route path="/login" element={<Navigate to="/connexion" replace />} />
        <Route path="/auth/login" element={<Navigate to="/connexion" replace />} />
        <Route path="/confidentialite" element={<PrivacyPage />} />
        <Route element={<RequireAuth />}>
          <Route element={<AppLayout />}>
            <Route path="/" element={<DashboardPage />} />
            <Route path="/notes" element={<NotesPage />} />
            <Route path="/ue" element={<UesPage />} />
            <Route path="/ue/:ueId" element={<UeDetailPage />} />
            <Route path="/ressources/:moduleId" element={<ResourceDetailPage />} />
            <Route path="/semestres" element={<SemestersPage />} />
            <Route path="/parametres" element={<SettingsPage />} />
          </Route>
        </Route>
        <Route path="*" element={<NotFoundPage />} />
      </Routes>
    </>
  )
}
