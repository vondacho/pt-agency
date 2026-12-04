<#--
  The agency's sign-in form: user name or e-mail, password, "Forgot password?" when the realm allows resetting it.
-->
<#import "template.ftl" as layout>
<#-- a staff portal (office, coaches, operator): its own words, and no sign-up (only customers sign up) -->
<#assign clientId = (client?? && client.clientId??)?then(client.clientId, "")>
<#assign portals = {"pta-backoffice": "Office", "pta-workspace": "Coach", "pta-console": "Admin"}>
<#assign staffPortal = portals[clientId]!"">
<@layout.registrationLayout displayMessage=!messagesPerField.existsError('username','password') displayInfo=false; section>
  <#if section = "header">
    <#if staffPortal?has_content>${msg("ptaSignIn" + staffPortal)}<#else>${msg("ptaSignInTo", (realm.displayName?has_content)?then(realm.displayName, "PT Agency"))}</#if>
  <#elseif section = "form">
    <#if realm.password>
      <form id="kc-form-login" class="pta-form" action="${url.loginAction}" method="post"
            onsubmit="this.querySelector('button[type=submit]').disabled = true; return true;" novalidate>
        <#if !usernameHidden??>
          <div class="pta-field<#if messagesPerField.existsError('username','password')> has-error</#if>">
            <label for="username" class="pta-label">
              <#if !realm.loginWithEmailAllowed>${msg("username")}<#elseif !realm.registrationEmailAsUsername>${msg("usernameOrEmail")}<#else>${msg("email")}</#if>
            </label>
            <input id="username" name="username" class="pta-input" type="text" value="${(login.username!'')}"
                   autocomplete="username" autofocus autocapitalize="none" spellcheck="false"
                   aria-invalid="<#if messagesPerField.existsError('username','password')>true<#else>false</#if>"
                   <#if messagesPerField.existsError('username','password')>aria-describedby="input-error"</#if>>
          </div>
        </#if>

        <div class="pta-field<#if messagesPerField.existsError('username','password')> has-error</#if>">
          <label for="password" class="pta-label">${msg("password")}</label>
          <input id="password" name="password" class="pta-input" type="password" autocomplete="current-password"
                 <#if usernameHidden??>autofocus</#if>
                 aria-invalid="<#if messagesPerField.existsError('username','password')>true<#else>false</#if>"
                 <#if messagesPerField.existsError('username','password')>aria-describedby="input-error"</#if>>
          <#if messagesPerField.existsError('username','password')>
            <span id="input-error" class="pta-field-error" role="alert">
              ${kcSanitize(messagesPerField.getFirstError('username','password'))?no_esc}
            </span>
          </#if>
        </div>

        <div class="pta-options">
          <#if realm.rememberMe && !usernameHidden??>
            <label class="pta-checkbox-label">
              <input id="rememberMe" name="rememberMe" type="checkbox" class="pta-checkbox" <#if login.rememberMe??>checked</#if>>
              ${msg("ptaKeepSignedIn")}
            </label>
          </#if>
          <#if realm.resetPasswordAllowed>
            <a class="forgot" href="${url.loginResetCredentialsUrl}">${msg("doForgotPassword")}</a>
          </#if>
        </div>

        <input type="hidden" id="id-hidden-input" name="credentialId" <#if auth.selectedCredential?has_content>value="${auth.selectedCredential}"</#if>>
        <div class="pta-actions">
          <button class="pta-button is-primary" name="login" id="kc-login" type="submit">${msg("doLogIn")}</button>
        </div>
      </form>
    </#if>
    <#if realm.password && realm.registrationAllowed && !registrationDisabled?? && !staffPortal?has_content>
      <p class="signup">${msg("ptaNewHere", (realm.displayName?has_content)?then(realm.displayName, "PT Agency"))} <a href="${url.registrationUrl}">${msg("ptaCreateAccount")}</a></p>
    </#if>
    <#if client?? && client.baseUrl?has_content>
      <p class="back"><a href="${client.baseUrl}"><#if staffPortal?has_content>${msg("ptaBackTo" + staffPortal)}<#else>${msg("ptaBackToSite")}</#if></a></p>
    </#if>
  </#if>
</@layout.registrationLayout>
