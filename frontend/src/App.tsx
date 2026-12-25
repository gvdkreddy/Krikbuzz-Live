import { useEffect } from 'react';
import { BrowserRouter, Route, Routes, useParams } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MatchPage } from './pages/MatchPage';
import { RealMatchPage } from './pages/RealMatchPage';
import { AdminPage } from './pages/AdminPage';
import { ProfilePage } from './pages/ProfilePage';
import { AuthModal } from './components/AuthModal';
import { useMatchStore } from './store/matchStore';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: 2,
      refetchOnWindowFocus: false,
    },
  },
});

function MatchRouteDispatcher() {
  const { matchId } = useParams<{ matchId?: string }>();
  if (matchId?.startsWith('real-')) {
    return <RealMatchPage />;
  }
  return <MatchPage />;
}

export function App() {
  const theme = useMatchStore((s) => s.theme);

  useEffect(() => {
    document.documentElement.classList.toggle('dark', theme === 'dark');
  }, [theme]);

  return (
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <Routes>
          <Route path="/" element={<MatchPage />} />
          <Route path="/match/:matchId" element={<MatchRouteDispatcher />} />
          <Route path="/match/:matchId/:tab" element={<MatchRouteDispatcher />} />
          <Route path="/admin" element={<AdminPage />} />
          <Route path="/profile" element={<ProfilePage />} />
          <Route path="/profile/edit" element={<ProfilePage />} />
          <Route path="/profile/settings" element={<ProfilePage />} />
          <Route path="/u/:username" element={<ProfilePage />} />
          <Route path="*" element={<MatchPage />} />
        </Routes>
        <AuthModal />
      </BrowserRouter>
    </QueryClientProvider>
  );
}

export default App;
