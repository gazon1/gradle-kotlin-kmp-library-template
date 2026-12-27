package com.example.consumer;

import com.example.library.Calculator;

final class UseLibrary {
    double sum() {
        return new Calculator().add(1, 2);
    }
}
