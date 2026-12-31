import { AxiosError, type AxiosResponse } from "axios";
import { describe, expect, it } from "vitest";
import { fieldErrors, getProblem, messageFor } from "./errors";
import { UnexpectedResponseError } from "./page";

const answered = (status: number, data: unknown) =>
  new AxiosError("failed", undefined, undefined, undefined, {
    status,
    data,
  } as AxiosResponse);

describe("getProblem", () => {
  it("reads the code, detail and field errors of a problem response", () => {
    const errors = [{ field: "title", message: "Required" }];
    expect(
      getProblem(answered(422, { code: "VALIDATION_FAILED", detail: "Bad", errors })),
    ).toEqual({ status: 422, code: "VALIDATION_FAILED", detail: "Bad", errors });
  });

  it.each(["<html></html>", null, { message: "no code" }])(
    "calls a body like %j unknown",
    (body) => {
      expect(getProblem(answered(500, body))).toMatchObject({
        status: 500,
        code: "UNKNOWN_ERROR",
      });
    },
  );

  it("reports a request with no response as a network error", () => {
    expect(getProblem(new AxiosError("offline"))).toMatchObject({
      status: null,
      code: "NETWORK_ERROR",
    });
  });

  it("recognises unexpected responses and other errors", () => {
    expect(getProblem(new UnexpectedResponseError("x")).code).toBe("UNEXPECTED_RESPONSE");
    expect(getProblem(new Error("boom")).detail).toBe("boom");
    expect(getProblem("boom").code).toBe("UNKNOWN_ERROR");
  });
});

describe("messageFor", () => {
  it("chooses the message by code, not by the server's wording", () => {
    const error = answered(409, { code: "USERNAME_TAKEN", detail: "server text" });
    expect(messageFor(error)).toBe("That username is already taken.");
  });

  it("uses the fallback for a code it does not know", () => {
    expect(messageFor(answered(400, { code: "NEW_CODE" }), "Nope.")).toBe("Nope.");
  });
});

describe("fieldErrors", () => {
  it("keeps the first message for each field", () => {
    const error = answered(422, {
      code: "VALIDATION_FAILED",
      errors: [
        { field: "email", message: "first" },
        { field: "email", message: "second" },
      ],
    });
    expect(fieldErrors(error)).toEqual({ email: "first" });
  });
});
