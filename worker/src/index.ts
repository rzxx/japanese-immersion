import { publishDue } from "./publication.ts";
import { deployAssets } from "./static-assets.ts";

export default {
  async scheduled(controller, env) {
    const count = await publishDue(
      env.DB,
      Math.floor(controller.scheduledTime / 1000),
      (publication) => deployAssets(env, publication),
    );
    if (count > 0) console.log(`Published ${count} edition revision(s).`);
  },
} satisfies ExportedHandler<Env>;
