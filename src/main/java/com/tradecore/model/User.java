package com.tradecore.model;

import java.io.Serializable;

public record User(String id, String name) implements Serializable {}
