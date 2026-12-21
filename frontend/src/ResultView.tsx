// Renders every outcome of a lookup as its own, distinct state.
// All text is rendered through React (escaped); nothing from the API is treated as HTML.
import type { LocateResponse, Outcome } from "./api";

interface Props {
  outcome: Outcome;
  onChooseCandidate: (address: string) => void;
}

export function ResultView({ outcome, onChooseCandidate }: Props) {
  switch (outcome.kind) {
    case "invalid":
      return (
        <section className="panel panel--warn" role="alert">
          <h2>Please check the address</h2>
          <ul>
            {outcome.messages.map((m) => (
              <li key={m}>{m}</li>
            ))}
          </ul>
        </section>
      );
    case "rateLimited":
      return (
        <section className="panel panel--warn" role="alert">
          <h2>Too many searches</h2>
          <p>Please wait a minute and try again.</p>
        </section>
      );
    case "unavailable":
      return (
        <section className="panel panel--error" role="alert">
          <h2>Service unavailable</h2>
          <p>
            We can&rsquo;t look up addresses right now. Please try again in a few minutes, or call
            us to report your incident.
          </p>
          {outcome.requestId && <p className="hint">Reference: {outcome.requestId}</p>}
        </section>
      );
    case "result":
      return <LocateResult data={outcome.data} onChooseCandidate={onChooseCandidate} />;
  }
}

function LocateResult({
  data,
  onChooseCandidate,
}: {
  data: LocateResponse;
  onChooseCandidate: (address: string) => void;
}) {
  const { address, candidates, zone, location, repairers } = data;

  if (address.status !== "CONFIRMED") {
    if (candidates.length === 0) {
      return (
        <section className="panel panel--warn" role="alert">
          <h2>We couldn&rsquo;t find that address</h2>
          <p>Check the street number and street name, and include the suburb and town or city.</p>
        </section>
      );
    }
    return (
      <section className="panel panel--warn">
        <h2>
          {address.status === "AMBIGUOUS" ? "Which address did you mean?" : "Is this the address?"}
        </h2>
        <p>
          We found more than one possible match, or we&rsquo;re not sure enough. Choose the right
          address so we don&rsquo;t send you to the wrong repairer.
        </p>
        <ul className="candidates">
          {candidates.map((c) => (
            <li key={c.address}>
              <button
                type="button"
                className="secondary"
                onClick={() => onChooseCandidate(c.address)}
              >
                {c.address}
              </button>
            </li>
          ))}
        </ul>
      </section>
    );
  }

  return (
    <section className="panel">
      <h2>Incident location</h2>
      <dl className="facts">
        <dt>Address</dt>
        <dd>{address.matched}</dd>
        {location && (
          <>
            <dt>Coordinates</dt>
            <dd>
              {location.lat.toFixed(5)}, {location.lon.toFixed(5)}
            </dd>
          </>
        )}
        <dt>Service zone</dt>
        <dd>{zone?.status === "MATCHED" ? `${zone.name} (${zone.id})` : "None"}</dd>
      </dl>
      <ZoneOutcome data={data} />
      {zone?.status === "MATCHED" && repairers.length > 0 && (
        <>
          <h3>Recommended repairers</h3>
          <ol className="repairers">
            {repairers.map((r) => (
              <li key={r.id}>
                <span className="repairer-name">{r.name}</span>
                <span className="distance">{r.distanceKm.toFixed(1)} km away</span>
                {r.phone && (
                  <a href={`tel:${r.phone.replace(/[^+0-9]/g, "")}`} className="phone">
                    {r.phone}
                  </a>
                )}
              </li>
            ))}
          </ol>
        </>
      )}
    </section>
  );
}

function ZoneOutcome({ data }: { data: LocateResponse }) {
  const { zone, repairers } = data;
  if (zone?.status === "OUTSIDE") {
    return (
      <div className="notice notice--info" role="status">
        <h3>Outside our repair network</h3>
        <p>
          This address isn&rsquo;t in one of our repair service areas. A claims handler will contact
          you to arrange a repairer.
        </p>
      </div>
    );
  }
  if (zone?.status === "MANUAL_REFERRAL") {
    return (
      <div className="notice notice--info" role="status">
        <h3>A specialist will arrange your repair</h3>
        <p>
          This location is handled by our specialist team. A claims handler will contact you to
          arrange a repairer.
        </p>
      </div>
    );
  }
  if (zone?.status === "MATCHED" && repairers.length === 0) {
    return (
      <div className="notice notice--info" role="status">
        <h3>No repairer available online</h3>
        <p>A claims handler will contact you to arrange a repairer in {zone.name}.</p>
      </div>
    );
  }
  return null;
}
