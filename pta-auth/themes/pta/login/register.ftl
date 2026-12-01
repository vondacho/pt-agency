<#--
  Creating a participant's account: names and e-mail (the user name). With e-mail verification on, Keycloak asks for the
  password only after the participant followed the link of the verification e-mail (so nobody sets a password on an
  address they do not own): passwordRequired is then absent here. The participant then completes their profile on
  pta-www.
-->
<#import "template.ftl" as layout>
<#macro field name label type="text" autocomplete="">
  <#assign hasError = messagesPerField.existsError(name)>
  <div class="pta-field<#if hasError> has-error</#if>">
    <label for="${name}" class="pta-label">${label}</label>
    <input id="${name}" name="${name}" class="pta-input" type="${type}"
           <#if type != "password">value="${((profile.attributesByName[name].value)!'')}"</#if>
           <#if autocomplete?has_content>autocomplete="${autocomplete}"</#if>
           aria-invalid="${hasError?c}" <#if hasError>aria-describedby="${name}-error"</#if>>
    <#if hasError>
      <span id="${name}-error" class="pta-field-error" role="alert">${kcSanitize(messagesPerField.get(name))?no_esc}</span>
    </#if>
  </div>
</#macro>
<@layout.registrationLayout displayMessage=!messagesPerField.existsError('firstName','lastName','email','username','password','password-confirm'); section>
  <#if section = "header">
    ${msg("ptaRegisterTitle")}
  <#elseif section = "form">
    <form id="kc-register-form" class="pta-form" action="${url.registrationAction}" method="post" novalidate
          onsubmit="this.querySelector('button[type=submit]').disabled = true; return true;">
      <@field name="firstName" label=msg("firstName") autocomplete="given-name"/>
      <@field name="lastName" label=msg("lastName") autocomplete="family-name"/>
      <@field name="email" label=msg("email") type="email" autocomplete="email"/>
      <#if !realm.registrationEmailAsUsername>
        <@field name="username" label=msg("username") autocomplete="username"/>
      </#if>
      <#if passwordRequired??>
        <@field name="password" label=msg("password") type="password" autocomplete="new-password"/>
        <@field name="password-confirm" label=msg("ptaPasswordAgain") type="password" autocomplete="new-password"/>
      </#if>
      <#if recaptchaRequired?? && (recaptchaVisible!false)>
        <div class="g-recaptcha" data-size="compact" data-sitekey="${recaptchaSiteKey}" data-action="${recaptchaAction}"></div>
      </#if>
      <p class="pta-help">
        <#if passwordRequired??>${msg("ptaRegisterCheckEmail")}<#else>${msg("ptaRegisterCheckEmailPassword")}</#if>
        ${msg("ptaRegisterThenProfile")}</p>
      <div class="pta-actions">
        <button class="pta-button is-primary" type="submit">${msg("ptaCreateMyAccount")}</button>
      </div>
    </form>
    <p class="back">${msg("ptaHaveAccount")} <a href="${url.loginUrl}">${msg("doLogIn")}</a></p>
  </#if>
</@layout.registrationLayout>
