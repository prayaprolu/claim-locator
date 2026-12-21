// Claim location form. Author: Sai Pranava Rayaprolu
import { useEffect, useId, useRef, useState, type FormEvent } from "react";
import { locate, type Outcome } from "./api";
import { MAX_LENGTH, validateAddress } from "./validation";
import { ResultView } from "./ResultView";

type State = { kind: "idle" } | { kind: "loading" } | Outcome;

export function App({ apiBaseUrl }: { apiBaseUrl: string }) {
  const [address, setAddress] = useState("");
  const [fieldError, setFieldError] = useState<string | null>(null);
  const [state, setState] = useState<State>({ kind: "idle" });
  const inputRef = useRef<HTMLInputElement>(null);
  const resultRef = useRef<HTMLDivElement>(null);
  const inputId = useId();
  const hintId = useId();
  const errorId = useId();

  // Move focus to the outcome so keyboard and screen-reader users hear it straight away.
  useEffect(() => {
    if (state.kind !== "idle" && state.kind !== "loading") resultRef.current?.focus();
  }, [state]);

  async function search(value: string) {
    const problem = validateAddress(value);
    setFieldError(problem);
    if (problem) {
      inputRef.current?.focus();
      return;
    }
    setState({ kind: "loading" });
    setState(await locate(apiBaseUrl, value.trim()));
  }

  function onSubmit(e: FormEvent) {
    e.preventDefault();
    void search(address);
  }

  function chooseCandidate(candidate: string) {
    setAddress(candidate);
    void search(candidate);
  }

  const loading = state.kind === "loading";
  const describedBy = fieldError ? `${hintId} ${errorId}` : hintId;

  return (
    <main className="page">
      <h1>Find a repairer</h1>
      <p className="lead">
        Tell us where the incident happened and we&rsquo;ll show the approved repairers nearest to
        it.
      </p>

      <form onSubmit={onSubmit} noValidate className="panel">
        <label htmlFor={inputId}>Incident street address</label>
        <p id={hintId} className="hint">
          New Zealand addresses only, for example: 1 Queen Street, Auckland Central, Auckland
        </p>
        <input
          id={inputId}
          ref={inputRef}
          type="text"
          name="address"
          autoComplete="street-address"
          maxLength={MAX_LENGTH + 20}
          value={address}
          onChange={(e) => setAddress(e.target.value)}
          aria-invalid={fieldError ? true : undefined}
          aria-describedby={describedBy}
          disabled={loading}
        />
        {fieldError && (
          <p id={errorId} className="field-error">
            {fieldError}
          </p>
        )}
        <button type="submit" disabled={loading}>
          {loading ? "Searching…" : "Find repairers"}
        </button>
      </form>

      <div aria-live="polite" className="sr-status">
        {loading ? "Searching for the address…" : ""}
      </div>

      {loading && (
        <div className="panel" aria-busy="true">
          <p>Searching for the address…</p>
        </div>
      )}

      {state.kind !== "idle" && state.kind !== "loading" && (
        <div ref={resultRef} tabIndex={-1} className="result-region">
          <ResultView outcome={state} onChooseCandidate={chooseCandidate} />
        </div>
      )}
    </main>
  );
}
