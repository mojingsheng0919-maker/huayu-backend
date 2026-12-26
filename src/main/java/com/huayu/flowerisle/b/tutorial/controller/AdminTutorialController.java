package com.huayu.flowerisle.b.tutorial.controller;

import com.huayu.flowerisle.b.common.ApiResponse;
import com.huayu.flowerisle.b.security.ActorProvider;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Batch;
import com.huayu.flowerisle.b.species.api.SpeciesModels.BatchResult;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Saved;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.AdminSort;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.PubState;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialEdit;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialForm;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialUpdate;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.Tutorials;
import com.huayu.flowerisle.b.tutorial.application.TutorialQueryService;
import com.huayu.flowerisle.b.tutorial.application.TutorialService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/admin/templates")
@PreAuthorize("hasAnyRole('EDITOR','ADMIN')")
public class AdminTutorialController {

    private static final String PRIVATE_NO_STORE = "private, no-store";
    private final TutorialQueryService queryService;
    private final TutorialService tutorialService;
    private final ActorProvider actors;

    public AdminTutorialController(
            TutorialQueryService queryService,
            TutorialService tutorialService,
            ActorProvider actors) {
        this.queryService = queryService;
        this.tutorialService = tutorialService;
        this.actors = actors;
    }

    /** M14。 */
    @GetMapping
    public ResponseEntity<ApiResponse<Tutorials>> list(
            @RequestParam(required = false, defaultValue = "1") @Min(1) int page,
            @RequestParam(required = false, defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) @Size(max = 80) String q,
            @RequestParam(required = false) @Min(1) @Max(5) Integer difficulty,
            @RequestParam(required = false) @Size(max = 40) String speciesId,
            @RequestParam(required = false) PubState status,
            @RequestParam(required = false, defaultValue = "LATEST") AdminSort sort) {
        return privateOk(
                queryService.listAdmin(
                        actors.current(), page, size, q, difficulty, speciesId, status, sort));
    }

    /** M15。 */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<TutorialEdit>> get(@PathVariable String id) {
        return privateOk(tutorialService.getEdit(actors.current(), id));
    }

    /** M16。 */
    @PostMapping
    public ResponseEntity<ApiResponse<Saved>> create(
            @RequestHeader("Idempotency-Key") @NotBlank @Size(min = 8, max = 128) String key,
            @Valid @RequestBody TutorialForm form) {
        ApiResponse<Saved> body =
                ApiResponse.ok(tutorialService.createDraft(actors.current(), key, form));
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE)
                .body(body);
    }

    /** M17。 */
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<Saved>> update(
            @PathVariable String id, @Valid @RequestBody TutorialUpdate update) {
        return privateOk(tutorialService.update(actors.current(), id, update));
    }

    /** M18。 */
    @PostMapping("/status")
    public ResponseEntity<ApiResponse<BatchResult>> changeStatus(
            @Valid @RequestBody Batch batch) {
        return privateOk(tutorialService.changeStatus(actors.current(), batch));
    }

    private static <T> ResponseEntity<ApiResponse<T>> privateOk(T value) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE)
                .body(ApiResponse.ok(value));
    }
}

