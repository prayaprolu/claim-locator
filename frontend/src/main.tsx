import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { App } from "./App";
import { loadApiBaseUrl } from "./api";
import "./styles.css";

const root = createRoot(document.getElementById("root")!);

loadApiBaseUrl()
  .then((apiBaseUrl) =>
    root.render(
      <StrictMode>
        <App apiBaseUrl={apiBaseUrl} />
      </StrictMode>,
    ),
  )
  .catch(() =>
    root.render(
      <p role="alert" className="panel panel--error">
        This service is not configured correctly. Please call us to report your incident.
      </p>,
    ),
  );
