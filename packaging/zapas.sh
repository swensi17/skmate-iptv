# Запуск AppImage: libmpv просит библиотеки, которые сборщик внутрь не кладёт, потому что системные лучше.
# Если в системе такой нет, берётся запасная из usr/lib/zapas.
sys=$(PATH="$PATH:/usr/sbin:/sbin" ldconfig -p 2>/dev/null || true)
for dir in "$this_dir"/usr/lib/zapas/*; do
  case "$sys" in *"${dir##*/} (libc6,x86-64"*) ;; *) LD_LIBRARY_PATH="${LD_LIBRARY_PATH:+$LD_LIBRARY_PATH:}$dir" ;; esac
done
export LD_LIBRARY_PATH="${LD_LIBRARY_PATH:-}"
