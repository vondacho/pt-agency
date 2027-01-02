"use client";

import { verifyTOTP } from "@/lib/actions/verify";
import { useSettledAction } from "@/lib/settled-action";
import { LoginSettings } from "@zitadel/proto/zitadel/settings/v2/login_settings_pb";
import { useTranslations } from "next-intl";
import { useRouter } from "next/navigation";
import { QRCodeSVG } from "qrcode.react";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Alert } from "./alert";
import { Button, ButtonVariants } from "./button";
import { CopyToClipboard } from "./copy-to-clipboard";
import { TextInput } from "./input";
import { Spinner } from "./spinner";
import { Translated } from "./translated";

type Props = {
  uri: string;
  secret: string;
  loginName?: string;
  sessionId?: string;
  requestId?: string;
  organization?: string;
  checkAfter?: boolean;
  loginSettings?: LoginSettings;
};

/**
 * Operhythm: Zitadel's form to add an authenticator app, for who is on a computer and for who is on the phone itself (a
 * link which opens the app, the key to type rather than the whole address), and which says when the code is wrong. Then
 * the code is always asked for once, as at a sign-in: the sessions of before have given none.
 */
export function TotpRegister({ uri, secret, loginName, requestId, organization }: Props) {
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);
  const router = useRouter();
  const runAction = useSettledAction();
  const { register, handleSubmit, formState } = useForm<{ code: string }>({ mode: "onChange", defaultValues: { code: "" } });
  const t = useTranslations("otp");
  const ours = useTranslations("pta.secondFactor");

  async function add({ code }: { code: string }) {
    setError("");
    setLoading(true);
    try {
      const answer = await runAction(() => verifyTOTP(code.replace(/\s/g, ""), loginName, organization));
      if (answer && "error" in answer) {
        setError(String(answer.error));
        return;
      }
      const params = new URLSearchParams();
      if (loginName) params.set("loginName", loginName);
      if (requestId) params.set("requestId", requestId);
      if (organization) params.set("organization", organization);
      router.push(`/otp/time-based?${params}`);
    } catch {
      setError(ours("wrong"));
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="pta-totp">
      <QRCodeSVG className="qr" value={uri} marginSize={2} />
      <p>
        <a href={uri}>{ours("onPhone")}</a>
      </p>
      <p className="pta-note">{ours("key")}</p>
      <div className="key">
        <code data-testid="secret">{secret.match(/.{1,4}/g)?.join(" ")}</code>
        <CopyToClipboard value={secret} />
      </div>
      <form className="w-full">
        <TextInput
          type="text"
          inputMode="numeric"
          autoComplete="one-time-code"
          {...register("code", { required: t("set.required.code") })}
          label={t("set.labels.code")}
          data-testid="code-text-input"
        />
        {error && (
          <div className="py-4" data-testid="error">
            <Alert>{error}</Alert>
          </div>
        )}
        <div className="mt-8 flex w-full flex-row items-center">
          <span className="flex-grow"></span>
          <Button
            type="submit"
            className="self-end"
            variant={ButtonVariants.Primary}
            disabled={loading || !formState.isValid}
            onClick={handleSubmit(add)}
            data-testid="submit-button"
          >
            {loading && <Spinner className="mr-2 h-5 w-5" />}
            <Translated i18nKey="set.submit" namespace="otp" />
          </Button>
        </div>
      </form>
    </div>
  );
}
