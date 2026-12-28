import type { Request, Response, Router } from 'express';
import { isStatus, problem, relay, ServiceError, uuid } from '@pta/portal-kit';
import type { Participant } from './participant.ts';
import type { Services } from './services.ts';
import { REFUSALS } from './refusals.ts';

type Json = Record<string, any>;
const PROGRAMMES_UNAVAILABLE = 'Your programmes are temporarily unavailable.';
const PROFILE_UNAVAILABLE = 'Your training profile is temporarily unavailable.';
const PROGRAM = new Set(['id', 'title', 'notes', 'weeks', 'start', 'sessions', 'updatedAt']);
const EXERCISE = new Set(['id', 'name', 'description', 'instructions', 'videoUrl', 'pictures']);
/** What the participant may write; anything else (a coach, a version…) is not theirs to say. */
const ANSWERS = new Set(['goals', 'level', 'sessionsPerWeek', 'minutesPerSession', 'equipment', 'conditions', 'injuries',
  'screening', 'medications', 'notes', 'consent']);

const pick = (value: unknown, keys: Set<string>): Json => (value != null && typeof value === 'object'
  ? Object.fromEntries(Object.entries(value).filter(([k]) => keys.has(k))) : {});
const exercisesOf = (view: Json): Json => (view.exercises != null && typeof view.exercises === 'object' ? view.exercises : {});

/** An exercise, reduced to what the client does it with. */
export const exerciseForTheClient = (exercise: unknown): Json => pick(exercise, EXERCISE);

/** The programme and its exercises, reduced to what the client follows them with. */
function programForTheClient(view: Json): Json {
  return {
    ...pick(view.program, PROGRAM),
    exercises: Object.fromEntries(Object.entries(exercisesOf(view)).map(([id, e]) => [id, exerciseForTheClient(e)])),
  };
}

/** Theirs, without the coach's notes. */
function profileForTheClient(anamnesis: Json): Json {
  if (anamnesis.review == null || typeof anamnesis.review !== 'object') return anamnesis;
  const { notes: _notes, coach: _coach, ...review } = anamnesis.review;
  return { ...anamnesis, review };
}

/**
 * The signed-in participant's training programmes in this business (pta-training's), with what they need of each
 * exercise, never how the library classifies it; and their training profile (their anamnesis): their own only. They
 * fill it in, consenting to the processing of these health data, change it, or erase it.
 */
export function trainingRoutes(api: Router, services: Services, participantOf: (req: Request, res: Response) => Promise<Participant>): void {
  const { training } = services;
  const followed = (req: Request, customer: string) => training.get<Json[]>(`/customers/${customer}/programs/followed`, services.of(req))
    .catch((f) => { throw relay(f, () => null, PROGRAMMES_UNAVAILABLE); });

  api.get('/me/programs', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinked();
    res.json((await followed(req, id)).map(programForTheClient));
  });
  /** A picture of an exercise of one of their programmes; any other is not theirs to see. */
  api.get('/me/programs/exercises/:exercise/pictures/:name', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinked();
    const exercise = uuid(req.params.exercise);
    const theirs = (await followed(req, id)).some((p) => Object.hasOwn(exercisesOf(p), exercise));
    if (!theirs) throw problem(404, 'No such picture.');
    const picture = await training.bytes(`/exercises/${exercise}/pictures/${encodeURIComponent(req.params.name)}`, services.of(req))
      .catch((f) => { throw relay(f, (status) => (status === 404 ? 'No such picture.' : null), PROGRAMMES_UNAVAILABLE); });
    res.set({ 'Content-Type': picture.contentType, 'Cache-Control': 'private, max-age=3600', 'X-Content-Type-Options': 'nosniff' })
      .send(picture.data);
  });

  /** Theirs, without the coach's notes; 204 when they have none yet. */
  api.get('/me/training-profile', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinked();
    try {
      res.json(profileForTheClient(await training.get(`/customers/${id}/anamnesis`, services.of(req))));
    } catch (failure) {
      if (!isStatus(failure, 404)) throw relay(failure, () => null, PROFILE_UNAVAILABLE);
      res.status(204).end();
    }
  });
  /** The words the profile is written with (goals, equipment, conditions, health questions…). */
  api.get('/me/training-profile/vocabulary', async (req, res) => {
    res.json(await training.get('/platform/vocabulary', services.of(req)).catch((f) => { throw relay(f, () => null, PROFILE_UNAVAILABLE); }));
  });
  /** Their answers (a new version, for their coach to review); the consent is required the first time. */
  api.put('/me/training-profile', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinkedFromSpa();
    if (req.body == null || typeof req.body !== 'object' || Array.isArray(req.body)) throw problem(400, 'Please answer the questions.');
    const theirs = pick(req.body, ANSWERS);
    const saved = await training.put<Json>(`/customers/${id}/anamnesis`, services.of(req, { body: theirs })).catch((f) => {
      // pta-training's reason for refusing the answers (consent missing, figures out of range…), else unavailable
      if (f instanceof ServiceError && f.status === 400) throw problem(400, f.detail() ?? REFUSALS.CheckAnswers, 'CheckAnswers');
      throw relay(f, () => null, PROFILE_UNAVAILABLE);
    });
    res.json(profileForTheClient(saved));
  });
  /** Erases it, every version: their consent withdrawn. */
  api.delete('/me/training-profile', async (req, res) => {
    const id = (await participantOf(req, res)).requireLinkedFromSpa();
    await training.delete(`/customers/${id}/anamnesis`, services.of(req)).catch((f) => { throw relay(f, () => null, PROFILE_UNAVAILABLE); });
    res.status(204).end();
  });
}
