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
      <section className="surface-card rounded-2xl p-4 sm:p-5 space-y-3">
        <div className="flex items-center gap-2">
          <Sparkles className="h-4 w-4 text-emerald-400" />
          <h3 className="text-sm font-bold">Ask the Match</h3>
          <span className="ml-auto text-[11px] text-[var(--text-secondary)]">
            {isReal ? 'Verified scorecard & snapshots · 5/min' : 'Grounded in live DB facts · 5/min'}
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
            className="flex-1 min-h-[44px] rounded-xl px-3.5 bg-[var(--bg-elevated)] border border-[var(--border-subtle)] text-sm"
          />
          <button
            type="button"
            onClick={handleVoice}
            aria-label="Ask by voice"
            className={`min-h-[44px] min-w-[44px] rounded-xl border inline-flex items-center justify-center transition ${
              listening
                ? 'border-red-400 bg-red-500/20 text-red-400'
                : 'border-[var(--border-subtle)] hover:bg-white/5'
            }`}
          >
            {listening ? <MicOff className="h-4 w-4" /> : <Mic className="h-4 w-4" />}
          </button>
          <button
            type="submit"
            disabled={loading}
            aria-label="Submit question"
            className="min-h-[44px] min-w-[44px] px-3.5 rounded-xl bg-emerald-500 hover:bg-emerald-400 disabled:opacity-50 text-slate-950 font-bold inline-flex items-center justify-center"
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
              className="min-h-[34px] px-3 rounded-full text-xs border border-[var(--border-subtle)] bg-[var(--bg-elevated)]/60 hover:border-emerald-400/50 transition"
            >
              {s}
            </button>
          ))}
        </div>

        {error && (
          <div role="alert" className="text-xs text-red-400 bg-red-500/10 border border-red-500/30 rounded-xl px-3 py-2">
            {error}
          </div>
        )}
      </section>

      <div className="space-y-3">
        {entries.length === 0 ? (
          <div className="surface-card rounded-2xl p-6 text-center text-sm text-[var(--text-secondary)]">
            Every answer is verified against computed match facts — off-topic questions and guesses are politely declined.
          </div>
        ) : (
          entries.map((entry) => (
            <article key={entry.id} className="surface-card rounded-2xl p-4 space-y-2">
              <div className="text-xs font-semibold text-emerald-400">Q: {entry.question}</div>
              <div className="flex items-start justify-between gap-2">
                <p className="text-sm leading-relaxed">{entry.answer}</p>
                <button
                  type="button"
                  onClick={() => speak(entry.answer)}
                  aria-label="Read answer aloud"
                  className="p-2 rounded-lg hover:bg-white/5 text-[var(--text-secondary)] shrink-0"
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
