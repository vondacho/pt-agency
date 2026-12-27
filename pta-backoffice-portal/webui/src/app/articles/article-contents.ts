import { Component, computed, inject, input, model, signal } from '@angular/core';

import { problemDetail } from '../api';
import { locale, t } from '../i18n/i18n';
import { ArticlesService, Content, MAX_CONTENTS, MAX_FILE } from './articles.service';

/**
 * What a digital product gives access to: files, chosen or dropped, and links to videos hosted elsewhere. Each is kept
 * at once, apart from the article's form; a new article is saved first.
 */
@Component({
  selector: 'pta-article-contents',
  templateUrl: './article-contents.html',
  // a file dropped beside the area made for it: the browser would leave the page to show it
  host: { '(document:dragover)': '$event.preventDefault()', '(document:drop)': '$event.preventDefault()' },
})
export class ArticleContents {
  private readonly service = inject(ArticlesService);
  protected readonly t = t;

  /** undefined: not saved yet */
  readonly article = input<string>();
  readonly contents = model<Content[]>([]);

  protected readonly busy = signal(false);
  protected readonly dragging = signal(false);
  protected readonly error = signal('');
  /** The one whose removal is to be confirmed. */
  protected readonly removing = signal<string | null>(null);
  /** The file being sent, by name. */
  protected readonly sending = signal('');
  protected readonly full = computed(() => this.contents().length >= MAX_CONTENTS);

  protected size(c: Content): string {
    const megabytes = (c.size ?? 0) / 1024 / 1024;
    return megabytes < 1
      ? `${new Intl.NumberFormat(locale(), { maximumFractionDigits: 0 }).format(Math.max(1, (c.size ?? 0) / 1024))} KB`
      : `${new Intl.NumberFormat(locale(), { maximumFractionDigits: 1 }).format(megabytes)} MB`;
  }

  protected href(c: Content): string {
    return c.url ?? `/api/articles/${this.article()}/contents/${c.id}`;
  }

  protected async pick(field: HTMLInputElement) {
    const files = [...(field.files ?? [])];
    field.value = '';
    await this.addFiles(files);
  }

  protected dragOver(event: DragEvent) {
    event.preventDefault();
    if (!this.busy()) this.dragging.set(true);
  }

  protected async drop(event: DragEvent) {
    event.preventDefault();
    this.dragging.set(false);
    if (!this.busy()) await this.addFiles([...(event.dataTransfer?.files ?? [])]);
  }

  /** One after the other: those before a refused one are kept. */
  private async addFiles(files: File[]) {
    if (!files.length) return;
    await this.run(async () => {
      for (const file of files) {
        if (file.size > MAX_FILE) throw new Error(t('article.fileTooLarge', { name: file.name }));
        this.sending.set(file.name);
        const added = await this.service.addFile(this.article()!, file);
        this.contents.update(all => [...all, added]);
      }
    });
  }

  protected async addLink(title: HTMLInputElement, url: HTMLInputElement) {
    if (!title.value.trim() || !url.value.trim()) {
      this.error.set(t('article.linkRequired'));
      return;
    }
    await this.run(async () => {
      const added = await this.service.addLink(this.article()!, title.value.trim(), url.value.trim());
      this.contents.update(all => [...all, added]);
      title.value = '';
      url.value = '';
    });
  }

  /** Asked twice: those who bought the product lose it too. */
  protected async remove(content: Content) {
    if (this.removing() !== content.id) {
      this.removing.set(content.id);
      return;
    }
    await this.run(async () => {
      await this.service.removeContent(this.article()!, content.id);
      this.contents.update(all => all.filter(c => c.id !== content.id));
    });
  }

  private async run(action: () => Promise<void>) {
    this.busy.set(true);
    this.error.set('');
    this.removing.set(null);
    try {
      await action();
    } catch (e) {
      this.error.set(e instanceof Error && !('status' in e) ? e.message : problemDetail(e));
    } finally {
      this.sending.set('');
      this.busy.set(false);
    }
  }
}
