package com.huayu.flowerisle.b.media.controller;

import com.huayu.flowerisle.b.common.ApiResponse;
import com.huayu.flowerisle.b.media.api.MediaModels.Asset;
import com.huayu.flowerisle.b.media.api.MediaModels.Confirm;
import com.huayu.flowerisle.b.media.api.MediaModels.Policy;
import com.huayu.flowerisle.b.media.api.MediaModels.UploadInput;
import com.huayu.flowerisle.b.media.application.MediaService;
import com.huayu.flowerisle.b.security.ActorProvider;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/media")
public class MediaController {

    private final MediaService mediaService;
    private final ActorProvider actors;

    public MediaController(MediaService mediaService, ActorProvider actors) {
        this.mediaService = mediaService;
        this.actors = actors;
    }

    /** M07。 */
    @PostMapping("/upload-policy")
    public ResponseEntity<ApiResponse<Policy>> uploadPolicy(
            @Valid @RequestBody UploadInput input) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(ApiResponse.ok(mediaService.createUploadPolicy(actors.current(), input)));
    }

    /** M08。 */
    @PostMapping("/confirm")
    public ResponseEntity<ApiResponse<Asset>> confirm(@Valid @RequestBody Confirm command) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(ApiResponse.ok(mediaService.confirm(actors.current(), command)));
    }

    /** M20。 */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<Asset>> get(@PathVariable String id) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(ApiResponse.ok(mediaService.getOwnAsset(actors.current(), id)));
    }
}

