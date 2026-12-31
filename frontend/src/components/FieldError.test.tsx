import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import FieldError from "./FieldError";

afterEach(cleanup);

describe("FieldError", () => {
  it("is announced as an alert and can be referred to by its field", () => {
    render(<FieldError id="title-error">Required</FieldError>);
    const alert = screen.getByRole("alert");
    expect(alert.textContent).toBe("Required");
    expect(alert.id).toBe("title-error");
  });
});
