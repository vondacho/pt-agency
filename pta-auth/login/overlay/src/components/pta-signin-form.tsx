"use client";

import { resetPassword, sendPassword } from "@/lib/actions/password";
import { handleServerActionResponse } from "@/lib/client-utils";
import { useSettledAction } from "@/lib/settled-action";
import { create } from "@zitadel/client";
import { ChecksSchema } from "@zitadel/proto/zitadel/session/v2/session_service_pb";
import { useTranslations } from "next-intl";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Alert, AlertType } from "./alert";
import { Button, ButtonVariants } from "./button";
import { TextInput } from "./input";
import { Spinner } from "./spinner";

type Inputs = {
  loginName: string;
  password: string;
};

type Props = {
  loginName?: string;
  requestId?: string;
  organization?: string;
  defaultOrganization?: string;
  allowPasswordReset: boolean;
};

/**
 * PT Agency: e-mail and password on one page, as the agency's sign-in always was (Login V2 asks for the login name
 * first). The password is checked with the login app's own action, which finds the account by its login name; an
 * unknown address fails as a wrong password does.
 */
export function PtaSignInForm({ loginName, requestId, organization, defaultOrganization, allowPasswordReset }: Props) {
  const { register, handleSubmit, formState, getValues } = useForm<Inputs>({
    mode: "onChange",
    defaultValues: { loginName: loginName ?? "", password: "" },
  });
  const t = useTranslations("pta");
  const router = useRouter();
  const runAction = useSettledAction();
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [info, setInfo] = useState("");

  async function signIn(values: Inputs) {
    setError("");
    setInfo("");
    setLoading(true);
    try {
      const response = await runAction(() =>
        sendPassword({
          loginName: values.loginName.trim(),
          organization,
          defaultOrganization,
          checks: create(ChecksSchema, { password: { password: values.password } }),
          requestId,
        }),
      );
      handleServerActionResponse(response, router, setError);
    } catch {
      setError(t("signInFailed"));
    } finally {
      setLoading(false);
    }
  }

  async function forgotPassword() {
    setError("");
    setInfo("");
    const name = getValues("loginName").trim();
    if (!name) {
      setError(t("emailFirst"));
      return;
    }
    setLoading(true);
    try {
      const response = await resetPassword({ loginName: name, organization, defaultOrganization, requestId });
      if (response && "error" in response && response.error) {
        setError(response.error);
        return;
      }
      setInfo(t("resetSent"));
      const params = new URLSearchParams({ loginName: name });
      if (organization) params.append("organization", organization);
      if (requestId) params.append("requestId", requestId);
      router.push("/password/set?" + params);
    } catch {
      setError(t("resetFailed"));
    } finally {
      setLoading(false);
    }
  }

  return (
    <form className="pta-form" onSubmit={handleSubmit(signIn)} noValidate>
      <TextInput
        type="email"
        autoComplete="username"
        autoCapitalize="none"
        autoCorrect="off"
        spellCheck={false}
        autoFocus={!loginName}
        {...register("loginName", { required: t("required") })}
        label={t("email")}
        data-testid="username-text-input"
      />
      <div className={error ? "animate-shake transform-gpu" : ""}>
        <TextInput
          type="password"
          autoComplete="current-password"
          autoFocus={!!loginName}
          {...register("password", { required: t("required") })}
          label={t("password")}
          data-testid="password-text-input"
        />
      </div>

      {allowPasswordReset && (
        <div className="pta-options">
          <button type="button" className="pta-link forgot" onClick={forgotPassword} disabled={loading} data-testid="reset-button">
            {t("forgotPassword")}
          </button>
        </div>
      )}

      {info && <Alert type={AlertType.INFO}>{info}</Alert>}
      {error && (
        <div data-testid="error">
          <Alert>{error}</Alert>
        </div>
      )}

      <div className="pta-actions">
        <Button
          type="submit"
          className="pta-submit"
          variant={ButtonVariants.Primary}
          disabled={loading || !formState.isValid}
          data-testid="submit-button"
        >
          {loading && <Spinner className="mr-2 h-5 w-5" />}
          {t("signIn")}
        </Button>
      </div>
    </form>
  );
}
