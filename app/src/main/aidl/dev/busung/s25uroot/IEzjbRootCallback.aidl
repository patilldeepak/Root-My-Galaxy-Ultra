package dev.busung.s25uroot;

interface IEzjbRootCallback {
    void onLog(String line);
    void onComplete(int exitCode, boolean ksuLoaded);
}
