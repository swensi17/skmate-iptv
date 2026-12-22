import { serveGuideWorker, type Port } from "./offthread";

serveGuideWorker(self as unknown as Port);
