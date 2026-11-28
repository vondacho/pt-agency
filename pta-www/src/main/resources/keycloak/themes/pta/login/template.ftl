<#--
  The page frame of the agency's sign-in pages, like pta-www's and pta-backoffice's: the header bar with the brand,
  a centered panel (title, messages, form, info), a footer. Keycloak's pages call it with
  <@layout.registrationLayout ...; section>; any parameter this frame does not use is accepted (others...).
-->
<#macro registrationLayout bodyClass="" displayInfo=false displayMessage=true displayRequiredFields=false showAnotherWayIfPresent=true others...>
<#assign backOffice = (client?? && client.clientId?? && client.clientId == "pta-backoffice")>
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <meta name="robots" content="noindex, nofollow">
  <meta name="color-scheme" content="light dark">
  <title>Sign in · PT Agency<#if backOffice> · Back office</#if></title>
  <link rel="icon" href="${url.resourcesPath}/img/favicon.ico">
  <#if properties.scripts?has_content>
    <#list properties.scripts?split(' ') as script>
      <script src="${url.resourcesPath}/${script}"></script>
    </#list>
  </#if>
  <#if properties.styles?has_content>
    <#list properties.styles?split(' ') as style>
      <link href="${url.resourcesPath}/${style}" rel="stylesheet">
    </#list>
  </#if>
  <#if scripts??>
    <#list scripts as script>
      <script src="${script}"></script>
    </#list>
  </#if>
</head>
<body class="pta ${bodyClass}">
<div class="canvas">
  <header class="site-header">
    <div class="bar container">
      <a class="brand" href="<#if client?? && client.baseUrl?has_content>${client.baseUrl}<#else>/</#if>">
        <span class="logo" aria-hidden="true">PT</span>
        <span class="brand-name">PT Agency<#if backOffice> <span class="sub">Back office</span></#if></span>
      </a>
    </div>
  </header>

  <main class="content">
    <div class="panel">
      <h1 id="page-title"><#nested "header"></h1>

      <#if auth?has_content && auth.showUsername() && !auth.showResetCredentials()>
        <p class="attempted">
          ${auth.attemptedUsername}
          <a href="${url.loginRestartFlowUrl}">Not you? Sign in as someone else</a>
        </p>
      </#if>

      <#if displayMessage && message?has_content && (message.type != 'warning' || !isAppInitiatedAction??)>
        <p class="pta-message is-${message.type}" role="<#if message.type == 'error'>alert<#else>status</#if>">
          ${kcSanitize(message.summary)?no_esc}
        </p>
      </#if>

      <#nested "form">

      <#if auth?has_content && auth.showTryAnotherWayLink() && showAnotherWayIfPresent>
        <form id="kc-select-try-another-way-form" action="${url.loginAction}" method="post" class="pta-options">
          <input type="hidden" name="tryAnotherWay" value="on">
          <a href="#" onclick="document.forms['kc-select-try-another-way-form'].requestSubmit();return false;">Try another way</a>
        </form>
      </#if>

      <#nested "socialProviders">

      <#if displayInfo>
        <div class="info"><#nested "info"></div>
      </#if>
    </div>
  </main>

  <footer class="site-footer">
    <div class="container">© PT Agency<#if backOffice> · Back office</#if></div>
  </footer>
</div>
</body>
</html>
</#macro>
