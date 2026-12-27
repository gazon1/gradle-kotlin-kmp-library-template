package com.example.consumer;

import com.example.library.Calculator;

public class SmokeTest {
    public static void main(String[] args) {
        if (new Calculator().add(2, 3) != 5) {
            throw new AssertionError("Unexpected calculator result");
        }
    }
}
