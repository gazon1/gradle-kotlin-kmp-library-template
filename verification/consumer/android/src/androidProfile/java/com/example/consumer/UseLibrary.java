package com.example.consumer;

import com.example.verification.AndroidProfileProbeKt;
import com.example.verification.ProfileProbeKt;

final class UseLibrary {
    String readLibrary() {
        return ProfileProbeKt.profileProbe() + AndroidProfileProbeKt.androidProfileProbe();
    }
}
