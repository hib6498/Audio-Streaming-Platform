//taken from: https://github.com/nikitadev-yt/react-image-cropper

import { useRef, useState, type ReactEventHandler } from "react";
import ReactCrop, { type Crop, type PixelCrop } from "react-image-crop";
import { convertToPixelCrop } from "react-image-crop";
import "react-image-crop/dist/ReactCrop.css";
import ActionButton from "@/components/ActionButton";
import FieldError from "@/components/FieldError";

import setCanvasPreview from "@/lib/setCanvasPreview";
import { compressImage } from "@/utils/imageUtils";
import { blobToFile } from "@/utils/blobUtils";
import { cn } from "@sglara/cn";
import { generateCenteredCrop } from "@/utils/imageUtils";
import { type SelectedFile } from "./SelectedFile.type";
import { updateAvatar } from "@/services/profileService";
import { messageFor } from "@/api/errors";
import useAuth from "@/hooks/useAuth";

const MIN_DIMENSION = 400;

interface PhotoPreviewProps {
  image: SelectedFile;
  /** Called after the avatar was saved on the server. */
  onUpdate: () => void;
}

const PhotoPreview: React.FC<PhotoPreviewProps> = ({ image, onUpdate }) => {
  const [crop, setCrop] = useState<Crop>();
  const [showPreview, setShowPreview] = useState<boolean>(false);
  const imageRef = useRef<HTMLImageElement>(null);
  const canvasPreviewRef = useRef<HTMLCanvasElement>(null);
  const [croppedBlob, setCroppedBlob] = useState<Blob | null>(null);

  const { avatarUpdated } = useAuth();
  const [isPending, setIsPending] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  //the actual image painted will have smaller dimensions compared to original so
  //this will set the minimum width of 200px x 200px crop relative to painted image in browser
  const minCropWidth = imageRef.current
    ? (MIN_DIMENSION / imageRef.current?.naturalWidth) * imageRef.current?.width
    : 0;

  const handleComplete = (c: PixelCrop) => {
    if (
      !imageRef.current ||
      !canvasPreviewRef.current ||
      !c?.width ||
      !c?.height
    )
      return;
    setCanvasPreview(imageRef.current, canvasPreviewRef.current, c);

    // Convert canvas to blob
    canvasPreviewRef.current.toBlob(
      (blob) => {
        if (blob) {
          setCroppedBlob(blob);
        }
      },
      "image/jpeg",
      0.8, // quality
    );
  };

  const onImageLoad: ReactEventHandler<HTMLImageElement> = (event) => {
    const centeredCrop = generateCenteredCrop(
      event.currentTarget,
      MIN_DIMENSION,
    );
    setCrop(centeredCrop);
    handleComplete(crop as PixelCrop);
  };

  const previewCroppedImage = () => {
    setShowPreview(true);
    setCanvasPreview(
      imageRef.current!,
      canvasPreviewRef.current!,
      convertToPixelCrop(
        crop as Partial<Crop>,
        imageRef.current!.width,
        imageRef.current!.height,
      ),
    );
  };

  const updateProfileAvatar = async () => {
    if (!croppedBlob) {
      setErrorMessage("Crop the image first.");
      return;
    }
    setIsPending(true);
    setErrorMessage(null);
    try {
      // The server accepts up to 5 MB; compressing keeps uploads small.
      const compressed = await compressImage(blobToFile(croppedBlob, image.name));
      await updateAvatar(blobToFile(compressed, image.name));
      avatarUpdated();
      onUpdate();
    } catch (error) {
      setErrorMessage(messageFor(error, "Could not save the picture."));
    } finally {
      setIsPending(false);
    }
  };

  return (
    <div className="flex flex-col gap-4">
      <h2 className="font-display text-xl font-bold">Crop your photo</h2>
      <div
        className={cn(
          "relative mx-auto flex h-fit w-fit max-w-full items-center justify-center overflow-hidden rounded-lg bg-raised",
          "min-w-" + MIN_DIMENSION,
        )}
      >
        <ReactCrop
          crop={crop}
          onChange={(_, pr) => setCrop(pr)}
          circularCrop
          keepSelection
          aspect={1}
          minWidth={minCropWidth}
          onComplete={handleComplete}
        >
          <img
            ref={imageRef}
            src={image.src}
            alt="The photo you chose, with a crop outline"
            style={{ maxHeight: "50vh" }}
            onLoad={onImageLoad}
          />
        </ReactCrop>

        {/* Canvas Preview (always rendered but shown/hidden using styles) */}
        <div
          className={cn(
            "absolute inset-0 flex items-center justify-center bg-canvas",
            { hidden: !showPreview },
          )}
        >
          <div className="overflow-clip rounded-full border border-line-strong object-contain">
            <canvas
              ref={canvasPreviewRef}
              style={{
                width: MIN_DIMENSION,
                height: MIN_DIMENSION,
              }}
            />
          </div>
        </div>
      </div>

      {image && crop ? (
        <div
          role="group"
          aria-label="View"
          className="mx-auto flex gap-1 rounded-full bg-raised p-1"
        >
          <button
            type="button"
            aria-pressed={!showPreview}
            onClick={() => setShowPreview(false)}
            className={cn(
              "min-h-9 rounded-full px-4 text-sm font-semibold transition-colors",
              !showPreview ? "bg-fg text-canvas" : "text-fg-muted hover:text-fg",
            )}
          >
            Crop
          </button>
          <button
            type="button"
            aria-pressed={showPreview}
            onClick={previewCroppedImage}
            className={cn(
              "min-h-9 rounded-full px-4 text-sm font-semibold transition-colors",
              showPreview ? "bg-fg text-canvas" : "text-fg-muted hover:text-fg",
            )}
          >
            Preview
          </button>
        </div>
      ) : null}
      <ActionButton
        onClick={updateProfileAvatar}
        disabled={!crop || isPending}
        className="ml-auto w-fit"
      >
        {isPending ? "Saving..." : "Save photo"}
      </ActionButton>
      {errorMessage && <FieldError>{errorMessage}</FieldError>}
    </div>
  );
};

export default PhotoPreview;
