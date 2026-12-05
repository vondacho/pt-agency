<#--
  The page frame of the agency's sign-in pages, like pta-www's and pta-backoffice's: the header bar with the brand,
  a centered panel (title, messages, form, info), a footer. Keycloak's pages call it with
  <@layout.registrationLayout ...; section>; any parameter this frame does not use is accepted (others...).
-->
<#--
  The business the sign-in is for: the organization it names (scope organization:<slug>, asked by the business's
  customer site), with its name and its site's address (attribute ptaSite), which serves its logo and colours, and the
  languages of its site (attribute ptaLanguages). Without one, the platform's brand (realm display name).
-->
<#function ptaBrandName>
  <#if org?? && org.name?has_content><#return org.name></#if>
  <#return (realm.displayName?has_content)?then(realm.displayName, "PT Agency")>
</#function>
<#function ptaBrandSite>
  <#if org?? && org.attributes?? && org.attributes["ptaSite"]??><#return org.attributes["ptaSite"][0]></#if>
  <#return "">
</#function>
<#-- where the brand and "back" lead: the business's customer site for its customers; a staff portal (office, coaches)
     of a business: nowhere, its pages need signing in; otherwise the client's own address -->
<#function ptaBrandHome>
  <#local staff = client?? && client.clientId?? && ["pta-backoffice", "pta-workspace"]?seq_contains(client.clientId)>
  <#if ptaBrandSite()?has_content><#return staff?then("", ptaBrandSite())></#if>
  <#if client?? && client.baseUrl?has_content><#return client.baseUrl></#if>
  <#return "/">
</#function>
<#macro registrationLayout bodyClass="" displayInfo=false displayMessage=true displayRequiredFields=false showAnotherWayIfPresent=true others...>
<#-- the portal signing in, named under the brand: the office's, the coaches', the operator's (none for the customers') -->
<#assign clientId = (client?? && client.clientId??)?then(client.clientId, "")>
<#assign portalKeys = {"pta-backoffice": "ptaPortalOffice", "pta-workspace": "ptaPortalCoach", "pta-console": "ptaPortalAdmin"}>
<#assign portal = (portalKeys[clientId]??)?then(msg(portalKeys[clientId]), "")>
<#-- the brand: the business's (its organization), else the platform's with its logo and colours from the environment -->
<#assign brandName = ptaBrandName()>
<#assign site = ptaBrandSite()>
<#assign brandLanguages = (org?? && org.attributes?? && org.attributes["ptaLanguages"]??)?then(org.attributes["ptaLanguages"], [])>
<#assign brandWords = brandName?split(" ")?filter(w -> w?has_content)>
<#-- "François Marques" → FM; a leading acronym stays as it is: "PT Agency" → PT -->
<#if brandWords?size gt 0 && brandWords[0]?matches("[A-Z]{2,3}")>
  <#assign brandInitials = brandWords[0]>
<#else>
  <#assign brandInitials><#list brandWords as w><#if w?index lt 2>${w[0]?upper_case}</#if></#list></#assign>
</#if>
<!DOCTYPE html>
<html lang="${(locale.currentLanguageTag)!'en'}">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <meta name="robots" content="noindex, nofollow">
  <meta name="color-scheme" content="light dark">
  <title>${msg("ptaPageTitle", brandName)}<#if portal?has_content> · ${portal}</#if></title>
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
  <#if site?has_content>
    <link href="${site}/brand/theme.css" rel="stylesheet">
  <#elseif properties.ptaBrandCss?has_content>
    <link href="${properties.ptaBrandCss}" rel="stylesheet">
  </#if>
  <#if scripts??>
    <#list scripts as script>
      <script src="${script}"></script>
    </#list>
  </#if>
</head>
<body class="pta ${bodyClass}">
<div class="canvas">
  <#-- the business's header, as on its site: its picture under its shade and colour (its theme.css) -->
  <header class="site-header<#if site?has_content> has-banner</#if>"<#if site?has_content> style="--pta-banner: url('${site}/brand/banner')"</#if>>
    <div class="bar container">
      <#if ptaBrandHome()?has_content><a class="brand" href="${ptaBrandHome()}"><#else><span class="brand"></#if>
        <#if site?has_content>
          <#-- its logo, if it has one; else its initials -->
          <img class="logo is-image" src="${site}/brand/logo" alt="" aria-hidden="true"
               onerror="this.hidden = true; this.nextElementSibling.hidden = false">
          <span class="logo" aria-hidden="true" hidden>${brandInitials}</span>
        <#elseif properties.ptaLogo?has_content>
          <img class="logo is-image" src="${properties.ptaLogo}" alt="" aria-hidden="true">
        <#else>
          <span class="logo" aria-hidden="true">${brandInitials}</span>
        </#if>
        <span class="brand-name">${brandName}<#if portal?has_content> <span class="sub">${portal}</span></#if></span>
      <#if ptaBrandHome()?has_content></a><#else></span></#if>
    </div>
  </header>

  <main class="content">
    <div class="panel">
      <h1 id="page-title"><#nested "header"></h1>

      <#if auth?has_content && auth.showUsername() && !auth.showResetCredentials()>
        <p class="attempted">
          ${auth.attemptedUsername}
          <a href="${url.loginRestartFlowUrl}">${msg("ptaNotYou")}</a>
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
          <a href="#" onclick="document.forms['kc-select-try-another-way-form'].requestSubmit();return false;">${msg("doTryAnotherWay")}</a>
        </form>
      </#if>

      <#nested "socialProviders">

      <#if displayInfo>
        <div class="info"><#nested "info"></div>
      </#if>
    </div>
  </main>

  <footer class="site-footer">
    <div class="container">
      © ${brandName}<#if portal?has_content> · ${portal}</#if>
      <#-- every portal's sign-in speaks the realm's languages; the portal passes its own (ui_locales) -->
      <#if realm.internationalizationEnabled && locale?? && locale.supported?size gt 1>
        <nav class="langs" aria-label="${msg("ptaLanguage")}">
          <#list locale.supported as l>
            <#-- the business's languages only, when it has its own -->
            <#if brandLanguages?size gt 0 && !brandLanguages?seq_contains(l.languageTag)><#continue></#if>
            <a href="${l.url}" lang="${l.languageTag}"<#if l.languageTag == locale.currentLanguageTag> aria-current="true"</#if>>${l.languageTag?upper_case}</a>
          </#list>
        </nav>
      </#if>
    </div>
  </footer>
</div>
</body>
</html>
</#macro>
