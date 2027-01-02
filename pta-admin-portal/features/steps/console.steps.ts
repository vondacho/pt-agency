import { type DataTable, Given, Then, When } from '@cucumber/cucumber';
import { Ensure, equals, includes, isPresent, not } from '@serenity-js/assertions';
import { type Activity, actorCalled, actorInTheSpotlight, Interaction, Task, Wait } from '@serenity-js/core';
import { BrowseTheWebWithPlaywright } from '@serenity-js/playwright';
import { By, Clear, Click, Enter, ModalDialog, Navigate, PageElement, PageElements, Select, Text, Value } from '@serenity-js/web';
import type { Page } from 'playwright-core';
import { accounts, hasFile, portal, stops, works } from './setup.ts';

const they = (...activities: Activity[]) => actorInTheSpotlight().attemptsTo(...activities);
const olga = (...activities: Activity[]) => actorCalled('Olga').attemptsTo(...activities);
const Part = (css: string, what: string) => PageElement.located(By.css(css)).describedAs(what);
const PartSaying = (css: string, words: string, what = `"${words}"`) => PageElement.located(By.cssContainingText(css, words)).describedAs(what);
const TheRefusal = () => Text.of(Part('main [role=alert]:not([data-people-unread])', 'the refusal'));
const TheNotice = () => Text.of(Part('main [role=status]', 'the notice'));
const ToldThat = (words: string) => Wait.until(TheRefusal(), includes(words));
const Reads = (words: string) => Wait.until(TheNotice(), includes(words));
const same = (what: string, found: unknown, expected: unknown) => {
  if (JSON.stringify(found) !== JSON.stringify(expected)) throw new Error(`${what}: ${JSON.stringify(found)}, not ${JSON.stringify(expected)}`);
};
/** The words, whatever spaces a currency is written with. */
const plain = (text: string) => text.replace(/\s+/g, ' ').trim();

const SLUGS: Record<string, string> = { 'Fabien Gérard': 'fabien-gerard', 'Demo Studio': 'demo-studio' };
const Field = (name: string) => Part(`[data-business] input[name=${name}]`, `the field "${name}"`);
const Status = () => Part('[data-business] select[name=status]', 'the status');
const Save = () => Click.on(Part('[data-business] button[type=submit]', 'the button to save'));
const Write = (value: string, name: string) => Task.where(`#actor writes "${value}"`, Clear.theValueOf(Field(name)), Enter.theValue(value).into(Field(name)));
const OpenBusiness = (name: string) => Task.where(`#actor looks at ${name}'s business`,
  Navigate.to(`/businesses/${SLUGS[name]}`),
  Wait.until(Value.of(Field('name')), equals(name)));

// the list
const BusinessRow = (name: string) => PartSaying('main tbody tr', name, `${name}, in the list`);
When('Olga looks at the businesses', () => olga(Navigate.to('/businesses'), Wait.until(Part('main tbody tr', 'a business'), isPresent())));
When('Olga opens the businesses', () => olga(Navigate.to('/businesses')));
Then('she sees:', async (table: DataTable) => {
  await they(Ensure.that(Text.ofAll(PageElements.located(By.css('main tbody td:first-child'))).describedAs('the businesses'), equals(table.hashes().map((row) => row.business))));
  for (const row of table.hashes()) {
    for (const [cell, said] of [['Status', row.status], ['Languages', row.languages], ['Sign-in', row['sign-in']]]) {
      await they(Ensure.that(Text.of(Part(`td[data-label="${cell}"]`, cell).of(BusinessRow(row.business))), includes(said)));
    }
  }
});
Then(/^she sees that (.*)'s address is (\S+)$/, (name: string, address: string) => they(Ensure.that(Text.of(BusinessRow(name)), includes(address))));
Then('she finds Fabien Gérard', () => they(Wait.until(BusinessRow('Fabien Gérard'), isPresent())));
Given('the registry of businesses does not answer', () => stops('businesses'));
Then('she is told that the businesses are temporarily unavailable', () => they(ToldThat('The businesses are temporarily unavailable.')));
const TryAgain = (within = 'main') => Click.on(PartSaying(`${within} [role=alert] button`, 'Try again'));
When('the registry answers again, and she tries again', async () => {
  await works('businesses');
  await they(TryAgain());
});

// registering, changing
Given('Olga reads French', () => portal.speaks('Olga', 'fr'));
When(/^Olga registers "(.*)" as (\S+), at (\S+)$/, (name: string, slug: string, address: string) => olga(
  Navigate.to('/businesses/new'),
  Wait.until(Field('slug'), isPresent()),
  Enter.theValue(slug).into(Field('slug')),
  Enter.theValue(name).into(Field('name')),
  Click.on(Part('[data-business] p button', 'the button to add an address')),
  Enter.theValue(address).into(Field('host')),
  Save(),
));
let last = '';
Then(/^she is told that (Studio Nord|Studio Sud|Demo Dance) is saved$/, (name: string) => {
  last = name;
  return they(Reads(`${name} is saved.`));
});
Then(/^(Studio Nord|Studio Sud) can have owners, staff and coaches$/, async (name: string) => {
  const slug = name.toLowerCase().replace(' ', '-');
  same('its roles', (await accounts.roles()).filter((role) => role.startsWith(`${slug}:`)), [`${slug}:owner`, `${slug}:staff`, `${slug}:coach`]);
});
Then('its customers can sign in at studio-nord.example', async () => same('where the sign-in comes back to',
  (await accounts.apps()).find((app) => app.name === 'pta-www')?.oidcConfig?.redirectUris, ['https://studio-nord.example/login']));
Then("she is told that this slug is another business's", () => they(ToldThat("This slug is another business's already.")));
Then('she reads "Une autre entreprise a déjà cet identifiant."', () => they(ToldThat('Une autre entreprise a déjà cet identifiant.')));
Then(/^what she typed is still there: "(.*)", at (\S+)$/, (name: string, address: string) => they(
  Ensure.that(Value.of(Field('name')), equals(name)), Ensure.that(Value.of(Field('host')), equals(address))));
Then("Fabien Gérard's business is as before", () => they(OpenBusiness('Fabien Gérard'),
  Ensure.that(Value.of(PageElements.located(By.css('[data-business] input[name=host]')).first()), equals('fabien-gerard.localhost'))));
Then(/^she is told that another business has the address (\S+)$/, (address: string) => they(ToldThat(`Another business has this address already: ${address}`)));
Given('the sign-in service does not answer', () => accounts.answers(false));
Then('she is told that Studio Sud is saved, but its sign-in is not ready', () => they(
  ToldThat('Studio Sud is saved, but its sign-in is not ready'),
  Wait.until(Value.of(Field('name')), equals('Studio Sud'))));
When('the sign-in service answers again, and she saves it again', () => {
  accounts.answers(true);
  return they(Save());
});
const First = () => Part('[data-business] .form > label.field:last-child select', 'the default language');
When('Olga renames Demo Studio "Demo Dance", in French first', () => olga(OpenBusiness('Demo Studio'),
  Write('Demo Dance', 'name'), Select.value('fr').from(First()), Save()));
Then('its page shows "Demo Dance", in French first', () => they(
  Ensure.that(Text.of(Part('main h1', 'the title')), equals(last)), Ensure.that(Value.of(First()), equals('fr'))));

When(/^Olga suspends Demo Studio, (and says yes|then says no)$/, (how: string) => olga(OpenBusiness('Demo Studio'),
  Select.value('SUSPENDED').from(Status()),
  how === 'and says yes' ? ModalDialog.acceptNext() : ModalDialog.dismissNext(),
  Save()));
Then('she was told that its three portals close at once', () => they(
  Reads('Demo Studio is saved.'), Ensure.that(ModalDialog.lastDialogMessage(), includes('Its three portals close at once'))));
Then(/^Demo Studio is (suspended|active)$/, (what: string) => they(Reads('Demo Studio is saved.'), Wait.until(Value.of(Status()), equals(what === 'active' ? 'ACTIVE' : 'SUSPENDED'))));
When('she opens it again', () => they(Select.value('ACTIVE').from(Status()), Save()));
Then('nothing was saved', () => they(Ensure.that(ModalDialog.lastDialogMessage(), includes('Suspend Demo Studio?')),
  Ensure.that(Part('main [role=status]', 'a notice'), not(isPresent()))));

// the owners
const PersonRow = (address: string) => PartSaying('[data-people] tbody tr', address, `${address}, among those who work there`);
const Badges = (address: string) => Text.ofAll(PageElements.located(By.css('.badge')).of(PersonRow(address))).describedAs(`what ${address} is`);
const Is = (address: string, ...badges: string[]) => Task.where(`#actor sees that ${address} is ${badges.join(', ')}`, Wait.until(Badges(address), equals(badges)));
const OwnerField = Part('[data-add-owner] input[name=email]', 'the e-mail address');
const MakeOwner = (address: string) => Task.where(`#actor makes ${address} an owner`,
  Enter.theValue(address).into(OwnerField), Click.on(Part('[data-add-owner] button[type=submit]', 'the button to add an owner')));
When("Olga looks at Fabien Gérard's business", () => olga(OpenBusiness('Fabien Gérard')));
When(/^Olga makes (\S+) an owner of Fabien Gérard's business$/, (address: string) => olga(OpenBusiness('Fabien Gérard'), MakeOwner(address)));
Then(/^she is told that (\S+) was sent an e-mail$/, (address: string) => they(Reads(`${address} is an owner now, and was sent an e-mail`)));
Then(/^she is told that (\S+) has an account already$/, (address: string) => they(Reads(`${address} is an owner now. They have an account already`)));
Then(/^(\S+@\S+) is an owner, and has not accepted yet$/, (address: string) => they(Is(address, 'owner', 'Invited')));
Then(/^(\S+@\S+) is an owner$/, (address: string) => they(Is(address, 'owner')));
Then(/^(\S+@\S+) is an owner and a coach$/, (address: string) => they(Is(address, 'owner', 'coach')));
Then(/^(\S+@\S+) has been invited once$/, async (address: string) => {
  await they(Wait.until(Part('main [role=status]', 'the notice'), isPresent()));
  same('invited', accounts.of(address).invited, 1);
});
Then(/^(\S+@\S+) does not work there$/, (address: string) => they(Wait.until(PersonRow(address), not(isPresent()))));
Then('Lucia still owns her own business, with the same password', () => {
  const lucia = accounts.of('lucia@example.ch');
  same('what Lucia is', [...lucia.roles].sort(), ['fabien-gerard:owner', 'lucia-nunez:coach', 'lucia-nunez:owner']);
  same('invited to choose a password', lucia.invited, 0);
});
Given('no e-mail leaves', () => accounts.mailsLeave(false));
Then(/^she is told that the e-mail to (\S+) did not leave$/, (address: string) => they(ToldThat(`${address} is an owner now, but the e-mail did not leave.`)));
When('e-mails leave again, and she sends the invitation again', () => {
  accounts.mailsLeave(true);
  return they(Click.on(PartSaying('[data-people] button', 'Send the invitation again')));
});
Then('she is told that this address was never confirmed', () => they(ToldThat('never confirmed')));
Then('she sees who works there:', async (table: DataTable) => {
  await they(Ensure.that(PageElements.located(By.css('[data-people] tbody tr')).count(), equals(table.hashes().length)));
  for (const { who, what } of table.hashes()) await they(Is(who, what));
});
const RemoveButton = (address: string) => PartSaying('button', 'Remove', `"Remove", for ${address}`).of(PersonRow(address));
Then(/^she can remove (\S+) only$/, (address: string) => they(
  Ensure.that(RemoveButton(address), isPresent()),
  Ensure.that(PageElements.located(By.cssContainingText('[data-people] tbody button', 'Remove')).count(), equals(1))));
Given("lucia@example.ch owns Fabien Gérard's business too", () => {
  accounts.of('lucia@example.ch').roles.push('fabien-gerard:owner');
});
Given('Olga is typing another name for it: "Fabien & Co"', () => olga(OpenBusiness('Fabien Gérard'), Write('Fabien & Co', 'name')));
const RemoveOwner = (address: string, yes = true) => Task.where(`#actor removes ${address}, and says ${yes ? 'yes' : 'no'}`,
  yes ? ModalDialog.acceptNext() : ModalDialog.dismissNext(), Click.on(RemoveButton(address)));
When(/^Olga removes (\S+@[\w.]+)$/, (address: string) => olga(OpenBusiness('Fabien Gérard'), Click.on(RemoveButton(address))));
When(/^Olga removes (\S+@[\w.]+), (and says yes|then says no)$/, (address: string, how: string) => olga(OpenBusiness('Fabien Gérard'), RemoveOwner(address, how === 'and says yes')));
When(/^the sign-in service stops answering, and she removes (\S+@[\w.]+), and says yes$/, (address: string) => {
  accounts.answers(false);
  return they(RemoveOwner(address));
});
// who lost their phone
const ResetButton = (address: string) => PageElement.located(By.css('button[data-second-factor]')).of(PersonRow(address)).describedAs(`"Reset second factor", for ${address}`);
Given(/^(\S+@\S+) has an app on a phone (?:he|she) lost$/, (address: string) => { accounts.of(address).factor = true; });
Given("the business's e-mails do not leave", () => stops('the news of a second factor removed'));
When(/^Olga resets the second factor of (\S+@[\w.]+), (and says yes|then says no)$/, (address: string, how: string) => olga(OpenBusiness('Fabien Gérard'),
  how === 'and says yes' ? ModalDialog.acceptNext() : ModalDialog.dismissNext(), Click.on(ResetButton(address))));
Then('she was told to make sure that it is really him who asks', () => they(
  Reads('second factor'), Ensure.that(ModalDialog.lastDialogMessage(), includes('Make sure that it is really them who asks'))));
Then(/^she reads that (\S+@\S+) was told by e-mail$/, (address: string) => they(Reads(`${address} has no second factor any more, and was told by e-mail.`)));
Then(/^she is asked to tell (\S+@\S+) herself$/, (address: string) => they(Reads(`${address} has no second factor any more, but the e-mail did not leave: please tell them.`)));
Then(/^(\S+@\S+) has no second factor any more$/, async (address: string) => {
  await they(Reads('second factor'));
  same('their second factor', !!accounts.of(address).factor, false);
});
Then(/^(\S+@\S+) still has his second factor$/, (address: string) => same('their second factor', !!accounts.of(address).factor, true));
Then('she is told that there is none', () => they(ToldThat('There is no second factor to reset.')));

Then('she is told to add another owner first', () => they(ToldThat('A business keeps one owner at least: add the new one first.')));
Then('she is told that the sign-in service is temporarily unavailable', () => they(ToldThat('The sign-in service is temporarily unavailable.')));
Then('the name she typed is still there: "Fabien & Co"', () => they(Ensure.that(Value.of(Field('name')), equals('Fabien & Co'))));

// the brand files
const CONTENT: Record<string, string> = {
  'logo.svg': '<svg xmlns="http://www.w3.org/2000/svg" width="8" height="8"/>', 'theme.css': ':root { --accent: #7a1f5c; }', 'holiday.txt': 'closed in August',
};
const Choose = (names: string[]) => Interaction.where(`#actor chooses ${names.join(', ')}`, async (actor) => {
  const page = await ((await BrowseTheWebWithPlaywright.as(actor).currentPage()) as unknown as { nativePage(): Promise<Page> }).nativePage();
  await page.locator('input[data-add-all]').setInputFiles(names.map((name) => ({ name, mimeType: 'application/octet-stream', buffer: Buffer.from(CONTENT[name]) })));
});
const FileNames = () => Text.ofAll(PageElements.located(By.css('.brand-files tbody td:nth-child(2)'))).describedAs('the brand files');
const FilesAre = (...names: string[]) => Wait.until(FileNames(), equals(names));
When(/^Olga adds (.*) to Fabien Gérard's brand$/, (list: string) => olga(OpenBusiness('Fabien Gérard'), Choose([...list.matchAll(/"([^"]+)"/g)].map((m) => m[1]))));
Then(/^she reads that logo\.svg was added, that theme\.css was added, and that holiday\.txt was left out$/, () => they(
  Wait.until(Text.ofAll(PageElements.located(By.css('.dropped li'))).describedAs('what became of the files').as((lines) => lines.map(plain)), equals([
    'logo.svg added', 'theme.css added', 'holiday.txt left out: not the name of a brand file']))));
Then('she reads that logo.svg was replaced', () => they(Wait.until(Text.of(Part('.dropped li', 'what became of the file')).as(plain), equals('logo.svg replaced'))));
Then('the brand has logo.svg and theme.css', () => they(FilesAre('logo.svg', 'theme.css')));
Then('the brand has logo.svg', () => they(FilesAre('logo.svg')));
Then('the brand still has logo.svg', () => they(FilesAre('logo.svg')));
Then('the brand has no file', () => they(Wait.until(PartSaying('main .empty', 'No brand file yet'), isPresent())));
Given('Fabien Gérard\'s brand has "logo.svg"', () => hasFile('logo.svg'));
When('Olga removes logo.svg, and is asked whether she really does', () => olga(OpenBusiness('Fabien Gérard'),
  Click.on(Part('[data-remove="logo.svg"]', 'the button to remove it')),
  Wait.until(Text.of(Part('[data-remove="logo.svg"]', 'the button to remove it')), includes('Really remove'))));
When('she says so', () => they(Click.on(Part('[data-remove="logo.svg"]', 'the button to really remove it'))));
Given('the brand files cannot be read', () => stops('brand files'));
Then('she is told that the brand files cannot be read, not that there is none', () => they(
  Wait.until(Part('[data-files-unread]', 'that the files cannot be read'), isPresent()),
  Ensure.that(PartSaying('main .empty', 'No brand file yet'), not(isPresent()))));
When('they can be read again, and she asks again', async () => {
  await works('brand files');
  await they(Click.on(Part('[data-files-unread] button', 'the button to try again')));
});

// the fees
const MONTHS: Record<string, [string, string]> = { 'October 2026': ['2026-10-01', '2026-10-31'], 'September 2026': ['2026-09-01', '2026-09-30'] };
const Day = (nth: number) => PageElements.located(By.css('main input[type=date]')).nth(nth);
When(/^Olga looks at the fees of (.*)$/, (month: string) => olga(
  Navigate.to('/fees'),
  Wait.until(Part('main input[type=date]', 'the period'), isPresent()),
  Enter.theValue(MONTHS[month][0]).into(Day(0)), Enter.theValue(MONTHS[month][1]).into(Day(1)),
  Click.on(PartSaying('main button', 'Show'))));
Then('she sees what each business took:', async (table: DataTable) => {
  await they(Wait.until(Part('main tbody tr', 'a business'), isPresent()));
  for (const row of table.hashes()) {
    for (const [cell, said] of [['Payments', row.payments], ['Taken', row.taken], ['Refunded', row.refunded], ['Platform keeps', row['platform keeps']]]) {
      await they(Ensure.that(Text.of(Part(`td[data-label="${cell}"]`, cell).of(BusinessRow(row.business))).as(plain), equals(said)));
    }
  }
});
Then('she reads "The platform keeps CHF 2.20 and €0.50."', () => they(Ensure.that(Text.of(Part('main .totals', 'the total')).as(plain), equals('The platform keeps CHF 2.20 and €0.50.'))));
Then('she is told that nothing was taken online', () => they(Wait.until(PartSaying('main .empty', 'No payment taken online in this period.'), isPresent())));
Given('the payments do not answer', () => stops('payments'));
Then('she is told that the payments are temporarily unavailable', () => they(ToldThat('The payments are temporarily unavailable.')));

// access
When('Dana opens the console', () => actorCalled('Dana').attemptsTo(Navigate.to('/')));
Then('she is told that the console is not hers', () => they(Wait.until(Part('.no-access', 'that she has no access'), isPresent())));
Then('nothing leads her to the businesses', () => they(Ensure.that(Part('a[href="/businesses"]', 'the way to the businesses'), not(isPresent()))));
