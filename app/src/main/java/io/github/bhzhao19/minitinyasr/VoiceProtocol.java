package io.github.bhzhao19.minitinyasr;

final class VoiceProtocol {
    static final int START = 1, AUDIO = 2, STOP = 3, CANCEL = 4;
    static final int PREVIEW = 5, RESULT = 6, ERROR = 7, COMMIT = 8, TURN_END = 9;
    private VoiceProtocol() {}
}
