import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { BrowserRouter } from "react-router";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import App from "./App";
import { AccessProvider } from "./access/access";
import "./index.css";

const root = document.getElementById("root");
if (root === null) {
  throw new Error("index.html has no #root to mount in");
}

createRoot(root).render(
  <StrictMode>
    <QueryClientProvider client={new QueryClient()}>
      <AccessProvider>
        <BrowserRouter>
          <App />
        </BrowserRouter>
      </AccessProvider>
    </QueryClientProvider>
  </StrictMode>,
);
