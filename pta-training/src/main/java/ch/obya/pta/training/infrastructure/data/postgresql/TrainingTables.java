package ch.obya.pta.training.infrastructure.data.postgresql;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import tools.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.vertx.mutiny.sqlclient.Pool;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.storage.Documents;

/** pta-training's tables in PostgreSQL (schema training), each aggregate a JSONB document (pta-storage). */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class TrainingTables {

    static final String SCHEMA = "training";

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Inject
    TenantContext tenant;

    private Documents<ExerciseDocument> exercises;
    private Documents<PackDocument> packs;
    private Documents<LicenceDocument> licences;
    private Documents<PurchaseDocument> purchases;
    private Documents<AdoptionDocument> adoptions;
    private Documents<ProgramDocument> programs;
    private Documents<AnamnesisDocument> anamneses;

    @jakarta.annotation.PostConstruct
    void init() {
        exercises = new Documents<>(pool, json, SCHEMA, "exercise", ExerciseDocument.class);
        packs = new Documents<>(pool, json, SCHEMA, "pack", PackDocument.class);
        licences = new Documents<>(pool, json, SCHEMA, "licence", LicenceDocument.class);
        purchases = new Documents<>(pool, json, SCHEMA, "purchase", PurchaseDocument.class);
        adoptions = new Documents<>(pool, json, SCHEMA, "adoption", AdoptionDocument.class);
        programs = new Documents<>(pool, json, SCHEMA, "program", ProgramDocument.class);
        anamneses = new Documents<>(pool, json, SCHEMA, "anamnesis", AnamnesisDocument.class);
    }

    /** The current business. */
    String business() {
        return tenant.current().value();
    }

    Pool pool() {
        return pool;
    }

    ObjectMapper json() {
        return json;
    }

    Documents<ExerciseDocument> exercises() {
        return exercises;
    }

    Documents<PackDocument> packs() {
        return packs;
    }

    Documents<LicenceDocument> licences() {
        return licences;
    }

    Documents<PurchaseDocument> purchases() {
        return purchases;
    }

    Documents<AdoptionDocument> adoptions() {
        return adoptions;
    }

    Documents<ProgramDocument> programs() {
        return programs;
    }

    Documents<AnamnesisDocument> anamneses() {
        return anamneses;
    }
}
