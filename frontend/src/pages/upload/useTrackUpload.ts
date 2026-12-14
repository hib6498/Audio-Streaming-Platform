import { useCallback, useState } from "react";
import { getProblem, messageFor } from "@/api/errors";
import {
  completeUpload,
  createUpload,
  putToStorage,
} from "@/services/trackService";
import {
  checkAudioFile,
  detectAudioType,
  titleFromFileName,
} from "@/utils/uploadRules";

export type UploadPhase =
  | { kind: "idle" }
  | { kind: "uploading"; progress: number }
  | { kind: "completing" }
  /** The file is stored and transcoding has been requested. */
  | { kind: "sent" }
  | { kind: "error"; message: string };

/**
 * The contract's upload flow in one place:
 * POST /uploads -> PUT to uploadUrl -> POST /uploads/{id}/complete (202).
 * Afterwards the caller polls `GET /tracks/{trackId}` until READY or FAILED.
 */
const useTrackUpload = () => {
  const [phase, setPhase] = useState<UploadPhase>({ kind: "idle" });
  const [trackId, setTrackId] = useState<number | null>(null);

  const start = useCallback(async (file: File): Promise<void> => {
    // Check first so a rejected file never leaves an orphan draft track.
    const problem = checkAudioFile(file);
    const contentType = detectAudioType(file);
    if (problem || !contentType) {
      setPhase({ kind: "error", message: problem ?? "Unsupported file." });
      return;
    }

    setTrackId(null);
    setPhase({ kind: "uploading", progress: 0 });

    let step: "create" | "storage" | "complete" = "create";
    try {
      const session = await createUpload({
        title: titleFromFileName(file.name),
        contentType,
        sizeBytes: file.size,
      });
      setTrackId(session.trackId);

      step = "storage";
      await putToStorage(session, file, (progress) =>
        setPhase({ kind: "uploading", progress }),
      );

      step = "complete";
      setPhase({ kind: "completing" });
      await completeUpload(session.uploadId);
      setPhase({ kind: "sent" });
    } catch (error) {
      const { code } = getProblem(error);
      const message =
        step === "storage" && code !== "NETWORK_ERROR"
          ? "The file could not be stored. Please try again."
          : messageFor(error, "The upload failed. Please try again.");
      setPhase({ kind: "error", message });
    }
  }, []);

  const reset = useCallback(() => {
    setTrackId(null);
    setPhase({ kind: "idle" });
  }, []);

  return { phase, trackId, start, reset };
};

export default useTrackUpload;
