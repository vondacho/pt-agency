<#--
  The agency's sign-in form: user name or e-mail, password, "Forgot password?" when the realm allows resetting it.
-->
<#import "template.ftl" as layout>
<#assign backOffice = (client?? && client.clientId?? && client.clientId == "pta-backoffice")>
<@layout.registrationLayout displayMessage=!messagesPerField.existsError('username','password') displayInfo=false; section>
  <#if section = "header">
    Sign in to <#if backOffice>the back office<#else>PT Agency</#if>
  <#elseif section = "form">
    <#if realm.password>
      <form id="kc-form-login" class="pta-form" action="${url.loginAction}" method="post"
            onsubmit="this.querySelector('button[type=submit]').disabled = true; return true;" novalidate>
        <#if !usernameHidden??>
          <div class="pta-field<#if messagesPerField.existsError('username','password')> has-error</#if>">
            <label for="username" class="pta-label">
              <#if !realm.loginWithEmailAllowed>User name<#elseif !realm.registrationEmailAsUsername>User name or e-mail<#else>E-mail</#if>
            </label>
            <input id="username" name="username" class="pta-input" type="text" value="${(login.username!'')}"
                   autocomplete="username" autofocus autocapitalize="none" spellcheck="false"
                   aria-invalid="<#if messagesPerField.existsError('username','password')>true<#else>false</#if>"
                   <#if messagesPerField.existsError('username','password')>aria-describedby="input-error"</#if>>
          </div>
        </#if>

        <div class="pta-field<#if messagesPerField.existsError('username','password')> has-error</#if>">
          <label for="password" class="pta-label">Password</label>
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
              Keep me signed in
            </label>
          </#if>
          <#if realm.resetPasswordAllowed>
            <a class="forgot" href="${url.loginResetCredentialsUrl}">Forgot password?</a>
          </#if>
        </div>

        <input type="hidden" id="id-hidden-input" name="credentialId" <#if auth.selectedCredential?has_content>value="${auth.selectedCredential}"</#if>>
        <div class="pta-actions">
          <button class="pta-button is-primary" name="login" id="kc-login" type="submit">Sign in</button>
        </div>
      </form>
    </#if>
    <#if realm.password && realm.registrationAllowed && !registrationDisabled?? && !backOffice>
      <p class="signup">New at PT Agency? <a href="${url.registrationUrl}">Create an account</a></p>
    </#if>
    <#if client?? && client.baseUrl?has_content>
      <p class="back"><a href="${client.baseUrl}">Back to <#if backOffice>the back office<#else>the site</#if></a></p>
    </#if>
  </#if>
</@layout.registrationLayout>
