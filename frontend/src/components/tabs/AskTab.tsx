import React, { useState } from 'react';
import { Sparkles, Send, Mic, MicOff, Volume2 } from 'lucide-react';
import { api, ApiClientError } from '../../lib/api';
import { useMatchStore } from '../../store/matchStore';

interface QAEntry {
  id: number;
  question: string;
  answer: string;
}

const DEMO_SUGGESTIONS = [
  'What is the current score?',
  'Who is the top scorer?',
  'Who is the best bowler?',
  'What is the required run rate?',
  'How many boundaries so far?',
  'Who got out last?',
];

const REAL_SUGGESTIONS = [
  'What is the current score?',
  'Who is the top scorer?',
  'Who took the most wickets?',
  'Who won the toss?',
  'How many boundaries?',
  'What happened in the previous over?',
];

export function AskTab({ matchId }: { matchId: string }) {
  const isReal = matchId.startsWith('real-');
  const suggestions = isReal ? REAL_SUGGESTIONS : DEMO_SUGGESTIONS;
  const { user, openAuthModal } = useMatchStore();
  const [question, setQuestion] = useState('');
  const [entries, setEntries] = useState<QAEntry[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [listening, setListening] = useState(false);

  const ask = async (q: string) => {
    const trimmed = q.trim();
    if (!trimmed) return;
    if (!user) {
      openAuthModal('Sign in to ask grounded factual questions about the live match.');
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const res = await api.ask(matchId, trimmed);
      setEntries((prev) => [{ id: Date.now(), question: trimmed, answer: res.answer }, ...prev]);
      setQuestion('');
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : 'Unable to get an answer right now.');
    } finally {
      setLoading(false);
    }
  };

  const handleVoice = () => {
    const SpeechRec = (window as unknown as { SpeechRecognition?: new () => unknown; webkitSpeechRecognition?: new () => unknown }).SpeechRecognition
      || (window as unknown as { webkitSpeechRecognition?: new () => unknown }).webkitSpeechRecognition;
    if (!SpeechRec) {
      setError('Voice input is not supported in this browser — type your question below.');
      return;
    }
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const recognition: any = new SpeechRec();
    recognition.lang = 'en-IN';
    recognition.interimResults = false;
    recognition.onstart = () => setListening(true);
    recognition.onend = () => setListening(false);
    recognition.onerror = () => {
      setListening(false);
      setError('Could not capture voice. Please try typing.');
    };
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    recognition.onresult = (event: any) => {
      const transcript = event?.results?.[0]?.[0]?.transcript;
      if (transcript) {
        setQuestion(transcript);
        void ask(transcript);
      }
    };
    recognition.start();
  };

  const speak = (text: string) => {
    if ('speechSynthesis' in window) {
      window.speechSynthesis.cancel();
      window.speechSynthesis.speak(new SpeechSynthesisUtterance(text));
    }
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    void ask(question);
  };

  return (
    <div className="space-y-4">
      <section className="surface-card rounded-lg p-4 sm:p-5 space-y-3">
        <div className="flex flex-wrap items-center gap-2 border-b border-[var(--border-subtle)] pb-2.5">
          <Sparkles className="h-4 w-4 text-[var(--accent-turf)]" />
          <h3 className="font-[var(--font-display)] text-lg font-bold uppercase tracking-wide">Ask the Analyst</h3>
          <span className="ml-auto text-[10px] font-mono uppercase tracking-wider text-[var(--text-secondary)]">
            {isReal ? 'Verified scorecard · 5/min' : 'Grounded DB facts · 5/min'}
          </span>
        </div>

        <form onSubmit={handleSubmit} className="flex items-center gap-2">
          <input
            type="text"
            maxLength={300}
            value={question}
            onChange={(e) => setQuestion(e.target.value)}
            placeholder="Ask about score, top scorer, run rate, partnerships…"
            aria-label="Ask a question about the match"
            className="flex-1 min-h-[44px] rounded-md px-3.5 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm placeholder:text-[var(--text-secondary)]"
          />
          <button
            type="button"
            onClick={handleVoice}
            aria-label="Ask by voice"
            className={`min-h-[44px] min-w-[44px] rounded-md border inline-flex items-center justify-center transition ${
              listening
                ? 'border-[#D94C3D] bg-[#D94C3D]/15 text-[var(--accent-wicket)]'
                : 'border-[var(--border-subtle)] hover:bg-[var(--bg-elevated)] text-[var(--text-secondary)]'
            }`}
          >
            {listening ? <MicOff className="h-4 w-4" /> : <Mic className="h-4 w-4" />}
          </button>
          <button
            type="submit"
            disabled={loading}
            aria-label="Submit question"
            className="min-h-[44px] min-w-[44px] px-3.5 rounded-md bg-[var(--text-primary)] hover:opacity-90 disabled:opacity-50 text-[var(--bg-stadium)] font-bold inline-flex items-center justify-center transition"
          >
            <Send className="h-4 w-4" />
          </button>
        </form>

        <div className="flex flex-wrap gap-1.5">
          {suggestions.map((s) => (
            <button
              key={s}
              type="button"
              onClick={() => void ask(s)}
              className="min-h-[34px] px-3 rounded-md text-xs border border-[var(--border-subtle)] bg-[var(--bg-elevated)]/60 hover:border-[var(--accent-turf)] hover:text-[var(--text-primary)] text-[var(--text-secondary)] transition"
            >
              {s}
            </button>
          ))}
        </div>

        {error && (
          <div role="alert" className="text-xs text-[var(--accent-wicket)] bg-[#D94C3D]/10 border border-[#D94C3D]/35 rounded-md px-3 py-2">
            {error}
          </div>
        )}
      </section>

      <div className="space-y-3">
        {entries.length === 0 ? (
          <div className="surface-card rounded-lg p-6 text-center text-sm text-[var(--text-secondary)]">
            Every answer is verified against computed match facts — off-topic questions and guesses are politely declined.
          </div>
        ) : (
          entries.map((entry) => (
            <article key={entry.id} className="surface-card rounded-lg border-l-[3px] border-l-[var(--accent-turf)] p-4 space-y-2">
              <div className="text-[11px] font-bold uppercase tracking-wider text-[var(--accent-turf)]">Q: {entry.question}</div>
              <div className="flex items-start justify-between gap-2">
                <p className="text-sm leading-relaxed">{entry.answer}</p>
                <button
                  type="button"
                  onClick={() => speak(entry.answer)}
                  aria-label="Read answer aloud"
                  className="p-2 rounded-md hover:bg-[var(--bg-elevated)] text-[var(--text-secondary)] shrink-0 transition"
                >
                  <Volume2 className="h-4 w-4" />
                </button>
              </div>
            </article>
          ))
        )}
      </div>
    </div>
  );
}
