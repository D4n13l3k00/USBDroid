/* Android builds use one daemon per isolated folder; POSIX mqueue IPC is disabled. */
#include <errno.h>
#include <stdlib.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>
#include "mtp.h"

/* The parent opens the private counters before chroot. No per-packet file writes. */
int msgqueue_handler_init(mtp_ctx *ctx) {
 ctx->msgqueue_id = -1;
 if (!getenv("USBDROID_TRAFFIC")) return 0;
 struct stat st;
 if (!fstat(3, &st) && S_ISREG(st.st_mode) && st.st_size == sizeof(mtp_traffic)) {
  void *page = mmap(NULL, sizeof(mtp_traffic), PROT_READ | PROT_WRITE, MAP_SHARED, 3, 0);
  if (page != MAP_FAILED) {
   ctx->traffic = page;
   ctx->traffic->pid = getpid();
  }
 }
 close(3);
 return 0;
}
int msgqueue_handler_deinit(mtp_ctx *ctx) {
 if (ctx->traffic) munmap(ctx->traffic, sizeof(mtp_traffic));
 return 0;
}
int get_message_queue(int create) { errno = ENOSYS; return -1; }
int send_message_queue(char *message) { errno = ENOSYS; return -1; }
int mq_close(int fd) { return 0; }
