/* tormoz <ядро> <занято, мкс> <свободно, мкс>: занимает ядро по расписанию. Поток, привязанный к этому ядру, идёт медленнее в (занято+свободно)/свободно раз. */
#define _GNU_SOURCE
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include <sys/resource.h>
#include <time.h>
static long now(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec * 1000000L + t.tv_nsec / 1000; }
int main(int c, char **v) {
  cpu_set_t s; CPU_ZERO(&s); CPU_SET(atoi(v[1]), &s); if (sched_setaffinity(0, sizeof s, &s)) return 1;
  struct sched_param p = { .sched_priority = 50 };
  if (sched_setscheduler(0, SCHED_FIFO, &p)) { setpriority(PRIO_PROCESS, 0, -20); puts("tormoz: nice"); } else puts("tormoz: fifo");
  fflush(stdout); long busy = atol(v[2]), idle = atol(v[3]);
  for (;;) { long e = now() + busy; while (now() < e); struct timespec t = { 0, idle * 1000 }; nanosleep(&t, 0); }
}
