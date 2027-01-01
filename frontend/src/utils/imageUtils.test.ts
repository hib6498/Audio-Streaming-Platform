import imageCompression from "browser-image-compression";
import { describe, expect, it, vi } from "vitest";
import { blobToFile } from "./blobUtils";
import { compressImage, generateCenteredCrop, isValidImageSize } from "./imageUtils";

vi.mock("browser-image-compression", () => ({ default: vi.fn() }));

const image = new File(["x"], "a.png", { type: "image/png" });

describe("isValidImageSize", () => {
  // despite its name, true means the image is too small
  it.each([
    [99, 200, true],
    [200, 99, true],
    [100, 100, false],
  ])("answers %i x %i with %s", (width, height, expected) => {
    expect(isValidImageSize(width, height, 100)).toBe(expected);
  });
});

describe("generateCenteredCrop", () => {
  it("centres a square of the minimum size", () => {
    const crop = generateCenteredCrop({ width: 400, height: 200 } as HTMLImageElement, 100);
    expect(crop).toEqual({ unit: "%", width: 25, height: 50, x: 37.5, y: 25 });
  });
});

describe("compressImage", () => {
  it("compresses with the default limits", async () => {
    vi.mocked(imageCompression).mockResolvedValue(image);
    await expect(compressImage(image)).resolves.toBe(image);
    expect(imageCompression).toHaveBeenCalledWith(image, {
      maxSizeMB: 1,
      maxWidthOrHeight: 800,
      useWebWorker: true,
    });
  });

  it("passes a failure on to the caller", async () => {
    vi.spyOn(console, "error").mockImplementation(() => undefined);
    vi.mocked(imageCompression).mockRejectedValue(new Error("bad image"));
    await expect(compressImage(image)).rejects.toThrow("bad image");
  });
});

describe("blobToFile", () => {
  it("keeps the type and takes the new name", () => {
    const file = blobToFile(new Blob(["x"], { type: "image/png" }), "b.png");
    expect(file).toMatchObject({ name: "b.png", type: "image/png" });
  });
});
