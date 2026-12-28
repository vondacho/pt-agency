import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { GenericContainer, type StartedTestContainer, Wait } from 'testcontainers';

const REPOSITORY = new URL('../../', import.meta.url);
/** From Docker Hub, as the services' own tests. */
const IMAGE = 'microcks/microcks-uber:1.13.2';

/**
 * The platform's services, played by Microcks from what each keeps in its {@code doc}: its contract, its examples and
 * what chooses them. Each service checks that its examples are true (ContractTest).
 */
export class ServicesPlayed {
  private constructor(private readonly container: StartedTestContainer) {}

  static async start(...modules: string[]): Promise<ServicesPlayed> {
    const played = new ServicesPlayed(await new GenericContainer(IMAGE)
      .withExposedPorts(8080)
      .withWaitStrategy(Wait.forHttp('/api/health', 8080))
      .start());
    for (const module of modules) {
      await played.load(module, 'openapi.json', true);
      await played.load(module, 'examples.yaml', false);
      await played.load(module, 'metadata.yaml', false).catch((failure) => {
        if ((failure as NodeJS.ErrnoException).code !== 'ENOENT') throw failure;
      });
    }
    return played;
  }

  /** Where a service answers, by its contract's title, e.g. Booking API. */
  url(api: string): string {
    return `${this.base}/rest/${encodeURIComponent(api)}/1.0.0`;
  }

  async stop(): Promise<void> {
    await this.container.stop();
  }

  private get base(): string {
    return `http://${this.container.getHost()}:${this.container.getMappedPort(8080)}`;
  }

  private async load(module: string, file: string, main: boolean): Promise<void> {
    const form = new FormData();
    form.set('file', new Blob([await readFile(fileURLToPath(new URL(`${module}/doc/${file}`, REPOSITORY)))]), file);
    const answer = await fetch(`${this.base}/api/artifact/upload?mainArtifact=${main}`, { method: 'POST', body: form });
    if (!answer.ok) throw new Error(`Microcks refused ${module}/doc/${file}: ${answer.status} ${await answer.text()}`);
  }
}
