package com.tradecore.engine;

import java.io.Serializable;

public record Reply(long sequence, boolean ok, String message, Object data)
    implements Serializable {}
