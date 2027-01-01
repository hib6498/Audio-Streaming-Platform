import { render, screen } from "@testing-library/react";
import { lazy } from "react";
import { describe, expect, it, vi } from "vitest";
import LoadBoundary from "./LoadBoundary";

const Broken = () => {
  throw new Error("chunk missing");
};

describe("LoadBoundary", () => {
  it("shows a placeholder, then the content", async () => {
    const Page = lazy(async () => ({ default: () => <p>Loaded</p> }));
    render(
      <LoadBoundary>
        <Page />
      </LoadBoundary>,
    );
    expect(screen.getByRole("status")).toBeDefined();
    expect(await screen.findByText("Loaded")).toBeDefined();
  });

  it("offers a reload on failure, and recovers when the page changes", () => {
    vi.spyOn(console, "error").mockImplementation(() => undefined);
    const view = render(
      <LoadBoundary resetKey="/a">
        <Broken />
      </LoadBoundary>,
    );
    expect(screen.getByRole("button", { name: "Reload" })).toBeDefined();

    view.rerender(
      <LoadBoundary resetKey="/b">
        <p>Another page</p>
      </LoadBoundary>,
    );
    expect(screen.getByText("Another page")).toBeDefined();
  });
});
