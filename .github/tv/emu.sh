# GPU=host: the machine's own graphics instead of the emulator's drawing by the processor.
X=; if [ "${GPU:-}" = host ]; then sudo apt-get install -y -q xvfb mesa-utils pciutils > /dev/null; mkdir -p out; { lspci | grep -iE 'vga|3d|display'; ls -l /dev/dri; xvfb-run -a glxinfo -B; } > out/gpu.txt 2>&1; cat out/gpu.txt; X='xvfb-run -a'; fi
nohup $X $ANDROID_HOME/emulator/emulator -avd tv -memory $RAM -cores $CORES -no-window -no-audio -no-boot-anim -no-snapshot -writable-system -gpu ${GPU:-swiftshader_indirect} ${KERNEL:+-qemu -append "${KERNEL//+/ }"} >> emu.log 2>&1 &
