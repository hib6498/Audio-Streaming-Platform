import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { QueryClientProvider } from "@tanstack/react-query";
import { createQueryClient } from "./queryClient.ts";
import { BrowserRouter } from "react-router-dom";
import AuthContextProvider from "@/context/AuthContextProvider.tsx";
import { MusicPlayerProvider } from "./context/MusicPlayerContextProvider.tsx";
import PlaylistContextProvider from "./context/PlaylistContextProvider.tsx";
import "./index.css";
import App from "./App.tsx";

const queryClient = createQueryClient();

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <AuthContextProvider>
          <PlaylistContextProvider>
            <MusicPlayerProvider>
              <App />
            </MusicPlayerProvider>
          </PlaylistContextProvider>
        </AuthContextProvider>
      </BrowserRouter>
    </QueryClientProvider>
  </StrictMode>,
);
