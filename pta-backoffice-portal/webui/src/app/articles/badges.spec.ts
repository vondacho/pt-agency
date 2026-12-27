import { labels, opens, read, themesFor, themeTag, toggleGrant, write } from './badges';

describe('badges', () => {
  it('loses no tag of an article read and written back', () => {
    for (const profile of [
      ['SESSION', 'COURSE'], ['SESSION', 'COURSE', 'SKI', 'KIDS'], ['SESSION', 'PERSONAL_TRAINING'], ['SESSION', 'MASSAGE'],
      ['PASS', 'TRIAL', 'ONE_MONTH'], ['SUBSCRIPTION', 'ONE_YEAR'], ['PROGRAM'], ['PRODUCT', 'DRINK'], ['DIGITAL'], ['EXERCISES', 'WELLNESS'],
      // unusual ones, kept as they are
      ['SESSION', 'COURSE', 'PERSONAL_TRAINING'], ['PASS', 'ONE_DAY', 'ONE_YEAR'], ['SESSION', 'COURSE', 'FREE', 'ONE_WEEK', 'TRIAL'],
    ]) {
      expect([...write(read(profile))].sort()).toEqual([...profile].sort());
    }
  });

  it('tells what an article is', () => {
    expect(read(['COURSE', 'SESSION', 'ZUMBA'])).toEqual({ type: 'GROUP', duration: '', trial: false, themes: ['ZUMBA'] });
    expect(read(['SESSION', 'MASSAGE']).type).toBe('OTHER_SESSION');
    expect(read(['ONE_MONTH', 'PASS', 'TRIAL'])).toEqual({ type: 'PASS', duration: 'ONE_MONTH', trial: true, themes: [] });
    expect(read(['PRODUCT', 'DRINK'])).toEqual({ type: 'PRODUCT', duration: '', trial: false, themes: ['DRINK'] });
    // products from before they were tagged so: tagged once saved
    expect(read(null).type).toBe('PRODUCT');
    expect(write(read(['DRINK']))).toEqual(['PRODUCT', 'DRINK']);
  });

  it('drops the validity of a pass that becomes something else', () => {
    expect(write({ type: 'GROUP', duration: 'ONE_YEAR', trial: true, themes: ['SKI'] })).toEqual(['SESSION', 'COURSE', 'SKI']);
  });

  it('makes a tag of a typed theme, unless it means something else', () => {
    expect(themeTag(' Ski, kids! ')).toBe('SKI_KIDS');
    expect(themeTag('Équilibre')).toBe('ÉQUILIBRE');
    expect(themeTag('one year')).toBeNull();
    expect(themeTag(' - ')).toBeNull();
  });

  it("offers the business's own themes", () => {
    const options = themesFor('GROUP', [{ profile: ['SESSION', 'COURSE', 'ZUMBA', 'FREE'] }, { profile: ['PASS'], grants: ['SESSION', 'SKI'] }], []);
    expect(options).toEqual(['WELLNESS', 'SAUNA', 'HAMMAM', 'SWIMMING', 'MASSAGE', 'SKI', 'ZUMBA']);
  });

  it('opens a session when all its tags are granted, SESSION going with the first choice', () => {
    const classes = toggleGrant([], 'COURSE');
    expect(classes).toEqual(['SESSION', 'COURSE']);
    expect(opens({ grants: classes }, { profile: ['SESSION', 'COURSE'] })).toBe(true);
    expect(opens({ grants: classes }, { profile: ['SESSION', 'COURSE', 'ZUMBA'] })).toBe(false);
    expect(toggleGrant(classes, 'COURSE')).toEqual([]);
  });

  it('says it in words', () => {
    expect(labels(['PASS', 'ONE_YEAR', 'SKI_KIDS'])).toEqual(['Pass', 'One year', 'Ski kids']);
  });
});
