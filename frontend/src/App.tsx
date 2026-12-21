import { useEffect } from 'react';
import { BrowserRouter, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MatchPage } from './pages/MatchPage';
import { AdminPage } from './pages/AdminPage';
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
          <Route path="/match/:matchId" element={<MatchPage />} />
          <Route path="/match/:matchId/:tab" element={<MatchPage />} />
          <Route path="/admin" element={<AdminPage />} />
          <Route path="*" element={<MatchPage />} />
        </Routes>
        <AuthModal />
      </BrowserRouter>
    </QueryClientProvider>
  );
}

export default App;
