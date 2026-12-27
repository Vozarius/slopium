# Nvidium terrain source port

Slopium contains modified Nvidium 0.3.0 source by Cortex (upstream: https://github.com/MCRcortex/nvidium), supplied locally at D:/_projects/nvidium. The relocated component is src/main/java/dev/slopium/terrain and assets/nvidium/shaders. It is licensed under LGPL-3.0; the LGPL and GPL texts are in META-INF/licenses. Existing copyright and source notices are retained. No original Nvidium binary is bundled or used as a runtime dependency.

Changes: NeoForge/Mojmap and Sodium 0.8.13 integration; quad encoder/AO and mesh segment adaptation; current resource loader; automatic capability/compatibility selection; conservative bounds; fenced readback/retirement; failure cleanup; GL state restoration; removal of unused extended-distance LRU query path; build and regression tests. The async BFS replacement of Sodium 0.5 scheduling is not used: Sodium 0.8 owns rebuild scheduling, native BE/sprite candidates and asynchronous mesh workers.

The matching Slopium sources JAR contains the modified component, shaders and build scripts. It may be modified and rebuilt with Java 21 and Gradle (see README.md). Do not restrict reverse engineering necessary to debug modifications of the LGPL component. Original Slopium code remains MIT; other incorporated components retain their notices.
