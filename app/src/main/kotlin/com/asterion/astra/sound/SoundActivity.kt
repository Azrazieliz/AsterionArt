package com.asterion.astra.sound

import android.os.Bundle
import android.media.MediaPlayer
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.asterion.art.creation.RefRole
import com.asterion.art.creation.ExecutionSignal
import com.asterion.art.runtime.ArtWorkspace
import com.asterion.art.studio.Palette
import com.asterion.sound.*
import java.io.File
import java.io.FileInputStream
import java.util.UUID
import kotlinx.coroutines.*

private enum class GeneratorMode(val label:String){ SONG("Song"), INSTRUMENTAL("Instrumental"), VOICE("Voice"), EFFECT("Sound effects") }
class SoundActivity:ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState);enableEdgeToEdge()
        val project=intent.getStringExtra("astra.project")
        setContent { MaterialTheme(colorScheme=Palette){ Generator(project) } }
    }
    @Composable private fun Generator(project:String?){
        val scope=rememberCoroutineScope()
        val notes=remember{SnackbarHostState()}
        val workspace=remember{ArtWorkspace.get(this)}
        val journal=remember{SoundDraftJournal(File(filesDir,"astra-sound-drafts"))}
        val profiles=remember{SoundProfiles(File(filesDir,"astra-sound-profiles"))}
        var profileRows by remember{mutableStateOf(profiles.latest())}
        var rows by remember{mutableStateOf(journal.list().filter{project==null||it.projectId==project})}
        var draftId by rememberSaveable{mutableStateOf(UUID.randomUUID().toString())}
        var mode by rememberSaveable{mutableStateOf(GeneratorMode.SONG)}
        var title by rememberSaveable{mutableStateOf("")}
        var direction by rememberSaveable{mutableStateOf("")}
        var text by rememberSaveable{mutableStateOf("")}
        var action by rememberSaveable{mutableStateOf("")}
        var duration by rememberSaveable{mutableStateOf("")}
        var language by rememberSaveable{mutableStateOf(SoundLanguage.JA)}
        var format by rememberSaveable{mutableStateOf(SoundFormat.WAV)}
        var purpose by rememberSaveable{mutableStateOf(ReferencePurpose.MUSICAL_STYLE)}
        var sources by remember{mutableStateOf<List<AudioReference>>(emptyList())}
        var activeProfile by rememberSaveable{mutableStateOf<String?>(null)}
        var artistUse by rememberSaveable{mutableStateOf(ArtistUse.LEAD)}
        var selectedArtists by remember{mutableStateOf<List<ArtistAssignment>>(emptyList())}
        var parent by rememberSaveable{mutableStateOf<String?>(null)}
        var profileName by rememberSaveable{mutableStateOf("")}
        var profileMusic by rememberSaveable{mutableStateOf("")}
        var profileLyrics by rememberSaveable{mutableStateOf("")}
        var profileVoice by rememberSaveable{mutableStateOf("")}
        var profilePerformance by rememberSaveable{mutableStateOf("")}
        var loading by remember{mutableStateOf(false)}
        val evidence=remember{mutableStateMapOf<String,AudioEvidence>()}
        val player=remember{mutableStateOf<MediaPlayer?>(null)}
        var playing by remember{mutableStateOf<String?>(null)}
        fun stop(){player.value?.release();player.value=null;playing=null}
        DisposableEffect(Unit){onDispose{stop()}}
        fun run(block:()->Unit){try{block()}catch(e:Exception){scope.launch{notes.showSnackbar(e.message?:"Operation failed")}}}
        fun refresh(){rows=journal.list().filter{project==null||it.projectId==project};profileRows=profiles.latest()}
        fun open(request:SoundRequest){
            draftId=request.id;parent=request.parentId;title=request.title;direction=request.intent.direction
            sources=request.references;format=request.format
            selectedArtists=emptyList();activeProfile=null;text="";action=""
            when(val i=request.intent){
                is MusicIntent->{mode=if(i.kind==MusicKind.SONG)GeneratorMode.SONG else GeneratorMode.INSTRUMENTAL;text=i.lyrics;language=i.language;selectedArtists=i.artists;duration=i.durationMillis?.let{(it/1000.0).toString()}.orEmpty()}
                is VoiceIntent->{mode=GeneratorMode.VOICE;text=i.dialogue;action=i.vocalAction;language=i.language;activeProfile=i.voice?.revision;duration=i.durationMillis?.let{(it/1000.0).toString()}.orEmpty()}
                is EffectIntent->{mode=GeneratorMode.EFFECT;duration=i.durationMillis?.let{(it/1000.0).toString()}.orEmpty()}
            }
        }
        fun request(id:String=draftId,ancestor:String?=parent):SoundRequest{
            val millis=duration.trim().takeIf{it.isNotEmpty()}?.toBigDecimal()?.multiply(java.math.BigDecimal(1000))?.longValueExact()
            val intent=when(mode){
                GeneratorMode.SONG,GeneratorMode.INSTRUMENTAL->MusicIntent(direction,if(mode==GeneratorMode.SONG)MusicKind.SONG else MusicKind.INSTRUMENTAL,
                    if(mode==GeneratorMode.SONG)text else "",language,selectedArtists,durationMillis=millis)
                GeneratorMode.VOICE->VoiceIntent(direction,text,action,activeProfile?.let{profiles.read(it).version},language,millis)
                GeneratorMode.EFFECT->EffectIntent(direction,millis)
            }
            return SoundRequest(id,intent,sources,project,ancestor,title,format)
        }
        val pick=rememberLauncherForActivityResult(OpenMultipleDocuments()){uris->
            if(uris.isNotEmpty())scope.launch{
                loading=true
                try{
                    val role=purpose
                    val refs=withContext(Dispatchers.IO){uris.map{AudioReference(workspace.references.import(it,role=RefRole.AUDIO),role)}}
                    sources=(sources+refs).distinctBy{it.asset.sha256 to it.purpose}
                }catch(e:Exception){notes.showSnackbar(e.message?:"Reference import failed")}finally{loading=false}
            }
        }
        val roles=when(mode){
            GeneratorMode.SONG,GeneratorMode.INSTRUMENTAL->listOf(ReferencePurpose.MUSICAL_STYLE,ReferencePurpose.LYRICAL_STYLE,ReferencePurpose.SINGING_IDENTITY,ReferencePurpose.RECONSTRUCTION_SOURCE)
            GeneratorMode.VOICE->listOf(ReferencePurpose.VOICE_IDENTITY,ReferencePurpose.RECONSTRUCTION_SOURCE)
            GeneratorMode.EFFECT->listOf(ReferencePurpose.SOUND_EFFECT,ReferencePurpose.RECONSTRUCTION_SOURCE)
        }
        LaunchedEffect(mode){if(purpose !in roles)purpose=roles.first()}
        Scaffold(snackbarHost={SnackbarHost(notes)}){inset->
            LazyColumn(Modifier.fillMaxSize().padding(inset),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                item{
                    Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        TextButton(onClick={finish()}){Text("Astra")}
                        Text("Sound",style=MaterialTheme.typography.headlineMedium)
                    }
                    Text("Create original music, voice and sound effects")
                    Text("Native synthesis is not yet available in this build. References, artist profiles and drafts are real local assets.",color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                item{
                    SoundChoice("Creation mode",GeneratorMode.entries,mode,{it.label}){mode=it}
                    OutlinedTextField(title,{title=it},label={Text("Title")},modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(direction,{direction=it},label={Text("Creative direction")},modifier=Modifier.fillMaxWidth().heightIn(min=110.dp))
                    if(mode==GeneratorMode.SONG||mode==GeneratorMode.VOICE){
                        OutlinedTextField(text,{text=it},label={Text(if(mode==GeneratorMode.SONG)"Lyrics (optional)"else"Dialogue / narration")},modifier=Modifier.fillMaxWidth())
                        SoundChoice("Language",SoundLanguage.entries,language,{when(it){SoundLanguage.JA->"Japanese";SoundLanguage.EN->"English";SoundLanguage.KO->"Korean";SoundLanguage.ZH->"Chinese"}}){language=it}
                    }
                    if(mode==GeneratorMode.VOICE)OutlinedTextField(action,{action=it},label={Text("Vocal action and performance")},modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(duration,{duration=it},label={Text("Desired duration in seconds (optional)")},modifier=Modifier.fillMaxWidth())
                    SoundChoice("Output format",SoundFormat.entries,format,{it.name}){format=it}
                }
                item{
                    Text("References",style=MaterialTheme.typography.titleLarge)
                    SoundChoice("Reference purpose",roles,purpose,{it.name.replace('_',' ').lowercase().replaceFirstChar(Char::uppercase)}){purpose=it}
                    OutlinedButton(enabled=!loading,onClick={pick.launch(arrayOf("audio/*"))}){Text(if(loading)"Staging or inspecting…"else"Add reference audio")}
                }
                items(sources,key={it.asset.id+it.purpose.name}){ref->
                    Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceContainer){
                        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                            Text(ref.asset.name,style=MaterialTheme.typography.titleMedium)
                            Text(ref.purpose.name.replace('_',' ').lowercase())
                            val key=ref.asset.sha256?:ref.asset.id
                            evidence[key]?.let{ev->Text(String.format(java.util.Locale.US,"%.2f s · %d Hz · %d channels · peak %.3f · RMS %.3f",ev.seconds,ev.rate,ev.channels,ev.peak,ev.rms))}
                            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                TextButton(onClick={run{
                                    if(playing==key){stop()}else{
                                        stop()
                                        val mp=MediaPlayer();player.value=mp
                                        FileInputStream(workspace.references.path(ref.asset)).use{mp.setDataSource(it.fd)}
                                        mp.setOnCompletionListener{stop()}
                                        mp.setOnErrorListener{_,_,_->stop();scope.launch{notes.showSnackbar("Audio playback failed")};true}
                                        playing=key;mp.setOnPreparedListener{if(player.value===it)it.start()};mp.prepareAsync()
                                    }
                                }}){Text(if(playing==key)"Stop"else"Play")}
                                TextButton(enabled=!loading,onClick={scope.launch{
                                    loading=true
                                    try{
                                        val ctx=currentCoroutineContext()
                                        evidence[key]=withContext(Dispatchers.IO){AudioInspection.inspect(workspace.references.path(ref.asset),ExecutionSignal{ctx.ensureActive()})}
                                    }catch(e:Exception){notes.showSnackbar(e.message?:"Audio analysis failed")}finally{loading=false}
                                }}){Text("Inspect")}
                                TextButton(onClick={if(playing==key)stop();sources=sources-ref}){Text("Remove")}
                            }
                        }
                    }
                }
                item{
                    Text("Artists & voices",style=MaterialTheme.typography.titleLarge)
                    if(mode==GeneratorMode.SONG||mode==GeneratorMode.INSTRUMENTAL){
                        SoundChoice("Artist role",ArtistUse.entries,artistUse,{it.name.lowercase().replaceFirstChar(Char::uppercase)}){artistUse=it}
                        profileRows.filter{it.kind==ProfileKind.ARTIST}.forEach{profile->
                            val assigned=ArtistAssignment(profile.version,artistUse)
                            FilterChip(selected=assigned in selectedArtists,onClick={selectedArtists=if(assigned in selectedArtists)selectedArtists-assigned else selectedArtists+assigned},label={Text(profile.name+" · "+artistUse.name.lowercase())})
                        }
                        selectedArtists.forEach{assignment->TextButton(onClick={selectedArtists=selectedArtists-assignment}){Text("Remove "+profiles.read(assignment.profile.revision).name+" · "+assignment.use.name.lowercase())}}
                    }else if(mode==GeneratorMode.VOICE){
                        profileRows.filter{it.kind==ProfileKind.VOICE}.forEach{profile->FilterChip(selected=activeProfile==profile.revision,onClick={activeProfile=if(activeProfile==profile.revision)null else profile.revision},label={Text(profile.name)})}
                    }
                    OutlinedTextField(profileName,{profileName=it},label={Text("New reference profile name")},modifier=Modifier.fillMaxWidth())
                    if(mode!=GeneratorMode.VOICE){
                        OutlinedTextField(profileMusic,{profileMusic=it},label={Text("Musical characteristics")},modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(profileLyrics,{profileLyrics=it},label={Text("Lyrical characteristics")},modifier=Modifier.fillMaxWidth())
                    }
                    OutlinedTextField(profileVoice,{profileVoice=it},label={Text("Vocal identity characteristics")},modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(profilePerformance,{profilePerformance=it},label={Text("Performance characteristics")},modifier=Modifier.fillMaxWidth())
                    OutlinedButton(enabled=profileName.isNotBlank(),onClick={run{
                        profiles.save(SoundProfile(name=profileName,kind=if(mode==GeneratorMode.VOICE)ProfileKind.VOICE else ProfileKind.ARTIST,
                            musicalStyle=profileMusic,lyricStyle=profileLyrics,vocalIdentity=profileVoice,performance=profilePerformance,references=sources))
                        profileName="";refresh()
                    }}){Text("Save reference profile")}
                }
                item{
                    Button(modifier=Modifier.fillMaxWidth(),onClick={run{journal.save(request());refresh();scope.launch{notes.showSnackbar("Creation draft saved")}}}){Text("Save creation draft")}
                    OutlinedButton(onClick={run{
                        val original=request();journal.save(original)
                        val child=request(UUID.randomUUID().toString(),original.id);journal.save(child);open(child);refresh()
                    }}){Text("Save variation")}
                    OutlinedButton(onClick={draftId=UUID.randomUUID().toString();parent=null;title="";direction="";text="";action="";sources=emptyList();selectedArtists=emptyList();activeProfile=null;duration=""}){Text("New independent creation")}
                    Text("Saved creations",style=MaterialTheme.typography.titleLarge)
                }
                items(rows,key={it.id}){row->OutlinedButton(modifier=Modifier.fillMaxWidth(),onClick={open(row)}){Text(row.title.ifBlank{row.intent.direction.ifBlank{"Untitled creation"}})}}
            }
        }
    }
}
@Composable private fun <T> SoundChoice(label:String,values:List<T>,selected:T,display:(T)->String,change:(T)->Unit){
    var expanded by remember{mutableStateOf(false)}
    Box{
        OutlinedButton(onClick={expanded=true}){Text("$label: ${display(selected)}")}
        DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}){
            values.forEach{value->DropdownMenuItem(text={Text(display(value))},onClick={change(value);expanded=false})}
        }
    }
}
