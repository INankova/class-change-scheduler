package com.classchange.makeup.policy;

import com.classchange.makeup.Preset;
import com.classchange.makeup.SuggestionPolicy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Policies {

    private final StoredPolicyRepository stored;

    public Policies(StoredPolicyRepository stored) {
        this.stored = stored;
    }

    @Transactional(readOnly = true)
    public SuggestionPolicy current(Preset preset) {
        return stored.findFirstByPresetOrderByVersionDesc(preset)
                .orElseThrow(() -> new IllegalStateException(
                        "no suggestion policy has ever been written for " + preset))
                .asPolicy();
    }
}
