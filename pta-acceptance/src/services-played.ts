import { existsSync } from 'node:fs';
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
    return ServicesPlayed.startFrom(...modules.map((module) => `${module}/doc`));
  }

  /** The same, from the repository's folders holding a contract, its examples and what chooses them. */
  static async startFrom(...folders: string[]): Promise<ServicesPlayed> {
    const played = new ServicesPlayed(await new GenericContainer(IMAGE)
      .withExposedPorts(8080)
      .withWaitStrategy(Wait.forHttp('/api/health', 8080))
      .start());
    for (const folder of folders) {
      // a service writes its contract in both: Microcks does not read the YAML of all of them
      const json = existsSync(fileURLToPath(new URL(`${folder}/openapi.json`, REPOSITORY)));
      await played.load(folder, json ? 'openapi.json' : 'openapi.yaml', true);
      await played.load(folder, 'examples.yaml', false);
      await played.load(folder, 'metadata.yaml', false).catch((failure) => {
        if ((failure as NodeJS.ErrnoException).code !== 'ENOENT') throw failure;
      });
    }
    return played;
  }

  /** Where a service answers, by its contract's title, e.g. Booking API. */
  url(api: string): string {
    return `${this.base}/rest/${encodeURIComponent(api)}/1.0.0`;
  }

  /** From now on this operation answers 503, until {@link inOrder}. No contract says so: any service may be out of order. */
  async outOfOrder(module: string, api: string, operation: string): Promise<void> {
    await this.upload(`${module}-failure.yaml`, `apiVersion: mocks.microcks.io/v1alpha1
kind: APIExamples
metadata:
  name: ${api}
  version: 1.0.0
operations:
  '${operation}':
    Out of order:
      request:
        parameters: { id: 00000000-0000-0000-0000-000000000503 }
      response:
        status: '503'
        mediaType: application/json
        body: {}
`, false);
    await this.answersWith(module, api, operation, 'Out of order');
  }

  /** From now on this operation answers with this example, whatever is asked, until {@link inOrder}. */
  async answersWith(module: string, api: string, operation: string, example: string): Promise<void> {
    await this.upload(`${module}-answer.yaml`, `apiVersion: mocks.microcks.io/v1alpha1
kind: APIMetadata
metadata:
  name: ${api}
  version: 1.0.0
operations:
  '${operation}':
    delay: 0
    dispatcher: GROOVY
    dispatcherRules: return "${example}"
`, false);
  }

  /** The module answers as its own metadata says again. */
  async inOrder(module: string): Promise<void> {
    await this.load(`${module}/doc`, 'metadata.yaml', false);
  }

  async stop(): Promise<void> {
    await this.container.stop();
  }

  private get base(): string {
    return `http://${this.container.getHost()}:${this.container.getMappedPort(8080)}`;
  }

  private async load(folder: string, file: string, main: boolean): Promise<void> {
    await this.upload(file, await readFile(fileURLToPath(new URL(`${folder}/${file}`, REPOSITORY)), 'utf8'), main);
  }

  private async upload(file: string, content: string, main: boolean): Promise<void> {
    const form = new FormData();
    form.set('file', new Blob([content]), file);
    const answer = await fetch(`${this.base}/api/artifact/upload?mainArtifact=${main}`, { method: 'POST', body: form });
    if (!answer.ok) throw new Error(`Microcks refused ${file}: ${answer.status} ${await answer.text()}`);
  }
}
