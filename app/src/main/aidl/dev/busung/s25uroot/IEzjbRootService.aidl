package dev.busung.s25uroot;

import dev.busung.s25uroot.IEzjbRootCallback;

interface IEzjbRootService {
    void runExploit(String timerAsset, String ksudAsset, String managerPackage, IEzjbRootCallback callback);
    boolean isReady();
    boolean isRooted();
    void destroy();
}
