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
    Create your account
  <#elseif section = "form">
    <form id="kc-register-form" class="pta-form" action="${url.registrationAction}" method="post" novalidate
          onsubmit="this.querySelector('button[type=submit]').disabled = true; return true;">
      <@field name="firstName" label="First name" autocomplete="given-name"/>
      <@field name="lastName" label="Last name" autocomplete="family-name"/>
      <@field name="email" label="E-mail" type="email" autocomplete="email"/>
      <#if !realm.registrationEmailAsUsername>
        <@field name="username" label="User name" autocomplete="username"/>
      </#if>
      <#if passwordRequired??>
        <@field name="password" label="Password" type="password" autocomplete="new-password"/>
        <@field name="password-confirm" label="Password again" type="password" autocomplete="new-password"/>
      </#if>
      <#if recaptchaRequired?? && (recaptchaVisible!false)>
        <div class="g-recaptcha" data-size="compact" data-sitekey="${recaptchaSiteKey}" data-action="${recaptchaAction}"></div>
      </#if>
      <p class="pta-help">
        <#if passwordRequired??>We send you an e-mail to check your address.
        <#else>We send you an e-mail to check your address: follow its link to choose your password.</#if>
        Then, on the agency's site, you complete your profile (birth date, address) to book sessions.</p>
      <div class="pta-actions">
        <button class="pta-button is-primary" type="submit">Create my account</button>
      </div>
    </form>
    <p class="back">Already have an account? <a href="${url.loginUrl}">Sign in</a></p>
  </#if>
</@layout.registrationLayout>
