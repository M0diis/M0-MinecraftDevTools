package me.m0dii.utils;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a static field as a persisted setting. Numbers are limited to {@code min..max} when {@code max > min}. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface Setting {
    String name();

    double min() default 0;

    double max() default 0;

    /** How much one click in the settings screen changes a number. */
    double step() default 1;
}
