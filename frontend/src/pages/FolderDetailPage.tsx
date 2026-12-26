import React, { useEffect, useState } from 'react';
import {
  Box,
  Typography,
  Paper,
  Button,
  Chip,
  Grid,
  Alert,
  Stack,
  IconButton,
  Tooltip,
  TextField,
  Autocomplete,
} from '@mui/material';
import { DetailPageSkeleton } from '../components/skeletons';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import ShareIcon from '@mui/icons-material/Share';
import FolderSpecialOutlinedIcon from '@mui/icons-material/FolderSpecialOutlined';
import QuizOutlinedIcon from '@mui/icons-material/QuizOutlined';
import PlayArrowIcon from '@mui/icons-material/PlayArrow';
import ArrowForwardIcon from '@mui/icons-material/ArrowForward';
import FlipCameraAndroidIcon from '@mui/icons-material/FlipCameraAndroid';
import BookmarkBorderIcon from '@mui/icons-material/BookmarkBorder';
import BookmarkIcon from '@mui/icons-material/Bookmark';
import EditIcon from '@mui/icons-material/Edit';
import DeleteOutlineIcon from '@mui/icons-material/DeleteOutline';
import PublicIcon from '@mui/icons-material/Public';
import LockOutlinedIcon from '@mui/icons-material/LockOutlined';
import ShuffleIcon from '@mui/icons-material/Shuffle';
import SearchIcon from '@mui/icons-material/Search';
import ClearIcon from '@mui/icons-material/Clear';
import PictureAsPdfIcon from '@mui/icons-material/PictureAsPdf';
import { useParams, useNavigate, useLocation } from 'react-router-dom';
import { Area, Flashcard, Folder, Question, Subject, TestCard } from '../types';
import {
  deleteFlashcard,
  getFolderById,
  getFlashcardsInFolder,
  getQuestionsInFolder,
  getTestsInFolder,
  getAreas,
  getSubjects,
  getSubjectsByArea,
  toggleFlashcardVisibility,
} from '../services/api';
import { QuestionCard } from '../components/questions/QuestionCard';
import { PALETTE_COLORS } from '../theme/theme';
import { useAuth } from '../context/AuthContext';
import { useNotification } from '../context/NotificationContext';
import { useAppTheme } from '../theme/ThemeContext';
import { SaveFlashcardToFolderModal } from '../components/folders/SaveFlashcardToFolderModal';
import { ExportDeckPdfModal } from '../components/folders/ExportDeckPdfModal';
import { EditFlashcardModal } from '../components/crud/EditFlashcardModal';
import { EditFolderModal } from '../components/crud/EditFolderModal';

interface FolderDetailPageProps {
  onBookmarkQuestion?: (question: Question) => void;
}

export const FolderDetailPage: React.FC<FolderDetailPageProps> = ({
  onBookmarkQuestion,
}) => {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const location = useLocation();
  const { user, isAdmin } = useAuth();
  const { mode } = useAppTheme();
  const isDark = mode === 'dark';

  const [folder, setFolder] = useState<Folder | null>(null);
  const [questions, setQuestions] = useState<Question[]>([]);
  const [tests, setTests] = useState<TestCard[]>([]);
  const [flashcards, setFlashcards] = useState<Flashcard[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const { notifyPrimary } = useNotification();

  const stateFrom = (location.state as { from?: string; fromTitle?: string } | null)?.from;
  const stateFromTitle = (location.state as { from?: string; fromTitle?: string } | null)?.fromTitle;

  const isTestFolder = folder?.folderType === 'TEST';
  const isFlashcardFolder = folder?.folderType === 'FLASHCARD';

  const handleBack = () => {
    if (stateFrom) {
      navigate(stateFrom);
    } else if (window.history.state && window.history.state.idx > 0) {
      navigate(-1);
    } else {
      navigate(isFlashcardFolder ? '/flashcards' : '/pastas');
    }
  };

  const backLabel =
    stateFromTitle ||
    (stateFrom?.includes('/flashcards')
      ? 'Voltar para Flashcards'
      : stateFrom?.includes('/perfil')
      ? 'Voltar para o Perfil'
      : isFlashcardFolder
      ? 'Voltar para Flashcards'
      : 'Voltar para Pastas');

  // Flashcards state
  const [flippedCardIds, setFlippedCardIds] = useState<Set<number>>(new Set());
  const [saveToFolderOpen, setSaveToFolderOpen] = useState<boolean>(false);
  const [selectedCardForFolder, setSelectedCardForFolder] = useState<Flashcard | null>(null);
  const [editModalOpen, setEditModalOpen] = useState<boolean>(false);
  const [cardToEdit, setCardToEdit] = useState<Flashcard | null>(null);
  const [editFolderModalOpen, setEditFolderModalOpen] = useState<boolean>(false);
  const [exportPdfModalOpen, setExportPdfModalOpen] = useState<boolean>(false);

  // Flashcards filters
  const [search, setSearch] = useState<string>('');
  const [selectedAreaId, setSelectedAreaId] = useState<number | ''>('');
  const [selectedSubjectId, setSelectedSubjectId] = useState<number | ''>('');
  const [areas, setAreas] = useState<Area[]>([]);
  const [subjects, setSubjects] = useState<Subject[]>([]);

  useEffect(() => {
    if (id) {
      loadFolderData(Number(id));
    }
  }, [id]);

  const loadFolderData = async (fId: number) => {
    setLoading(true);
    try {
      const folderData = await getFolderById(fId);
      setFolder(folderData);

      if (folderData.folderType === 'TEST') {
        const tList = await getTestsInFolder(fId);
        setTests(tList);
      } else if (folderData.folderType === 'FLASHCARD') {
        const [fList, aList, sList] = await Promise.all([
          getFlashcardsInFolder(fId, {
            areaId: selectedAreaId || undefined,
            subjectId: selectedSubjectId || undefined,
            search: search.trim() || undefined,
          }),
          getAreas(),
          selectedAreaId ? getSubjectsByArea(Number(selectedAreaId)) : getSubjects(),
        ]);
        setFlashcards(fList);
        setAreas(aList);
        setSubjects(sList);
      } else {
        const qList = await getQuestionsInFolder(fId);
        setQuestions(qList);
      }
    } catch (err) {
      console.error('Erro ao carregar dados da pasta:', err);
    } finally {
      setLoading(false);
    }
  };

  const handleFilterFlashcards = async (
    areaId: number | '' = selectedAreaId,
    subjectId: number | '' = selectedSubjectId,
    searchTerm: string = search
  ) => {
    if (!id || !isFlashcardFolder) return;
    try {
      const fList = await getFlashcardsInFolder(Number(id), {
        areaId: areaId || undefined,
        subjectId: subjectId || undefined,
        search: searchTerm.trim() || undefined,
      });
      setFlashcards(fList);
    } catch (err) {
      console.error('Erro ao filtrar flashcards:', err);
    }
  };

  const handleAreaChange = async (areaId: number | '') => {
    setSelectedAreaId(areaId);
    setSelectedSubjectId('');
    if (areaId) {
      try {
        const sList = await getSubjectsByArea(Number(areaId));
        setSubjects(sList);
      } catch (err) {
        console.error('Erro ao carregar matérias:', err);
      }
    } else {
      try {
        const sList = await getSubjects();
        setSubjects(sList);
      } catch (err) {
        console.error('Erro ao carregar matérias:', err);
      }
    }
    handleFilterFlashcards(areaId, '', search);
  };

  const handleSubjectChange = (subjectId: number | '') => {
    setSelectedSubjectId(subjectId);
    handleFilterFlashcards(selectedAreaId, subjectId, search);
  };

  const handleSearchChange = (term: string) => {
    setSearch(term);
    handleFilterFlashcards(selectedAreaId, selectedSubjectId, term);
  };

  const handleClearFilters = () => {
    setSearch('');
    setSelectedAreaId('');
    setSelectedSubjectId('');
    handleFilterFlashcards('', '', '');
  };

  const hasActiveFilters = Boolean(search.trim() || selectedAreaId || selectedSubjectId);

  const handleStartFolderStudy = (shuffle?: boolean) => {
    if (!folder) return;
    const params = new URLSearchParams();
    params.append('folderId', String(folder.id));
    if (selectedAreaId) params.append('areaId', String(selectedAreaId));
    if (selectedSubjectId) params.append('subjectId', String(selectedSubjectId));
    if (search.trim()) params.append('search', search.trim());
    if (shuffle) params.append('shuffle', 'true');
    navigate(`/flashcards/estudo?${params.toString()}`, {
      state: { from: `/pastas/${folder.id}`, fromTitle: `Voltar para ${folder.name}` }
    });
  };

  const handleShare = () => {
    navigator.clipboard.writeText(window.location.href);
    notifyPrimary('Link da pasta copiado para a área de transferência!');
  };

  const toggleCardFlip = (cardId: number) => {
    setFlippedCardIds((prev) => {
      const next = new Set(prev);
      if (next.has(cardId)) {
        next.delete(cardId);
      } else {
        next.add(cardId);
      }
      return next;
    });
  };

  const handleToggleFlashcardVisibility = async (cardId: number) => {
    try {
      await toggleFlashcardVisibility(cardId);
      if (id) loadFolderData(Number(id));
    } catch (err) {
      console.error('Erro ao alterar visibilidade do flashcard:', err);
    }
  };

  const handleDeleteFlashcard = async (cardId: number) => {
    if (window.confirm('Tem certeza que deseja excluir este flashcard?')) {
      try {
        await deleteFlashcard(cardId);
        if (id) loadFolderData(Number(id));
      } catch (err) {
        console.error('Erro ao excluir flashcard:', err);
      }
    }
  };

  if (loading) {
    return <DetailPageSkeleton />;
  }

  if (!folder) {
    return (
      <Box sx={{ mb: 6 }}>
        <Button
          startIcon={<ArrowBackIcon />}
          onClick={handleBack}
          sx={{ mb: 3, color: 'text.secondary', fontWeight: 600 }}
        >
          {backLabel}
        </Button>
        <Alert severity="error" sx={{ borderRadius: 1 }}>
          Pasta não encontrada no sistema.
        </Alert>
      </Box>
    );
  }

  return (
    <Box sx={{ mb: 6 }}>
      <Box
        sx={{
          display: 'flex',
          flexDirection: { xs: 'column', md: 'row' },
          justifyContent: 'space-between',
          alignItems: { xs: 'stretch', md: 'center' },
          gap: 2,
          mb: 3,
        }}
      >
        <Button
          startIcon={<ArrowBackIcon />}
          onClick={handleBack}
          sx={{ alignSelf: { xs: 'flex-start', md: 'center' }, color: 'text.secondary', fontWeight: 600 }}
        >
          {backLabel}
        </Button>

        <Stack
          direction="row"
          spacing={1}
          alignItems="center"
          flexWrap="wrap"
          sx={{
            gap: 1,
            '& > *': {
              flexGrow: { xs: 1, sm: 0 },
            },
          }}
        >
          {isFlashcardFolder && (
            <Stack direction="row" spacing={1} alignItems="center" sx={{ flexGrow: { xs: 1, sm: 0 } }}>
              <Button
                variant="contained"
                startIcon={<PlayArrowIcon />}
                onClick={() => handleStartFolderStudy(false)}
                disabled={flashcards.length === 0}
                sx={{
                  flexGrow: 1,
                  borderRadius: 1,
                  fontWeight: 700,
                  backgroundColor: PALETTE_COLORS.success,
                  color: '#0f2910',
                }}
              >
                Praticar Deck ({flashcards.length})
              </Button>

              <Tooltip title="Praticar em ordem aleatória">
                <span>
                  <Button
                    variant="outlined"
                    startIcon={<ShuffleIcon />}
                    onClick={() => handleStartFolderStudy(true)}
                    disabled={flashcards.length === 0}
                    sx={{
                      borderRadius: 1,
                      fontWeight: 700,
                    }}
                  >
                    Aleatório
                  </Button>
                </span>
              </Tooltip>

              <Tooltip title="Exportar resumo deste deck em PDF">
                <span>
                  <Button
                    variant="outlined"
                    startIcon={<PictureAsPdfIcon />}
                    onClick={() => setExportPdfModalOpen(true)}
                    disabled={flashcards.length === 0}
                    sx={{
                      borderRadius: 1,
                      fontWeight: 700,
                    }}
                  >
                    Exportar PDF
                  </Button>
                </span>
              </Tooltip>
            </Stack>
          )}

          {!isTestFolder && !isFlashcardFolder && (
            <Stack direction="row" spacing={1} alignItems="center" sx={{ flexGrow: { xs: 1, sm: 0 } }}>
              <Button
                variant="contained"
                startIcon={<PlayArrowIcon />}
                onClick={() => navigate(`/questoes/estudo?folderId=${folder.id}`)}
                disabled={questions.length === 0}
                sx={{
                  flexGrow: 1,
                  borderRadius: 1,
                  fontWeight: 700,
                  backgroundColor: PALETTE_COLORS.primary,
                }}
              >
                Praticar Questões ({questions.length})
              </Button>

              <Tooltip title="Praticar em ordem aleatória">
                <span>
                  <Button
                    variant="outlined"
                    startIcon={<ShuffleIcon />}
                    onClick={() => navigate(`/questoes/estudo?folderId=${folder.id}&random=true`)}
                    disabled={questions.length === 0}
                    sx={{
                      borderRadius: 1,
                      fontWeight: 700,
                    }}
                  >
                    Aleatório
                  </Button>
                </span>
              </Tooltip>
            </Stack>
          )}

          {(isAdmin || (user && folder.createdByUser?.id === user.id)) && (
            <Button
              variant="outlined"
              startIcon={<EditIcon />}
              onClick={() => setEditFolderModalOpen(true)}
              sx={{ borderRadius: 1, fontWeight: 700, flexGrow: { xs: 1, sm: 0 } }}
            >
              {isFlashcardFolder ? 'Editar Deck' : 'Editar Pasta'}
            </Button>
          )}

          <Button
            variant="outlined"
            startIcon={<ShareIcon />}
            onClick={handleShare}
            sx={{ borderRadius: 1, fontWeight: 700, flexGrow: { xs: 1, sm: 0 } }}
          >
            Compartilhar Pasta
          </Button>
        </Stack>
      </Box>

      {/* Header da Pasta */}
      <Paper
        elevation={4}
        sx={{
          p: { xs: 2.5, sm: 4 },
          borderRadius: 1,
          mb: 4,
          borderLeft: `8px solid ${folder.color}`,
          overflow: 'hidden',
        }}
      >
        <Box
          sx={{
            display: 'flex',
            flexDirection: { xs: 'column', sm: 'row' },
            alignItems: { xs: 'flex-start', sm: 'center' },
            justifyContent: 'space-between',
            gap: 1.5,
            mb: 1.5,
          }}
        >
          <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5, minWidth: 0, flex: 1 }}>
            <FolderSpecialOutlinedIcon sx={{ color: folder.color, fontSize: { xs: 28, sm: 36 }, flexShrink: 0 }} />
            <Typography
              variant="h4"
              sx={{
                fontWeight: 800,
                fontSize: { xs: '1.25rem', sm: '1.75rem', md: '2.125rem' },
                wordBreak: 'break-word',
                overflowWrap: 'break-word',
                minWidth: 0,
              }}
            >
              {folder.name}
            </Typography>
          </Box>
          <Chip
            label={
              isTestFolder
                ? 'Caderno de Provas'
                : isFlashcardFolder
                ? 'Deck de Flashcards'
                : 'Caderno de Questões'
            }
            size="small"
            sx={{
              flexShrink: 0,
              backgroundColor: `${folder.color}25`,
              color: folder.color,
              fontWeight: 800,
            }}
          />
        </Box>

        {folder.description && (
          <Typography
            variant="body1"
            sx={{
              color: 'text.secondary',
              mb: 2,
              wordBreak: 'break-word',
              overflowWrap: 'break-word',
            }}
          >
            {folder.description}
          </Typography>
        )}

        <Typography variant="body2" sx={{ color: 'text.secondary', fontWeight: 600 }}>
          {isTestFolder
            ? `${tests.length} provas organizadas nesta pasta`
            : isFlashcardFolder
            ? `${flashcards.length} flashcards organizados neste deck`
            : `${questions.length} questões organizadas nesta pasta`}
        </Typography>
      </Paper>

      {/* Conteúdo da Pasta */}
      {isTestFolder ? (
        tests.length === 0 ? (
          <Alert severity="info" sx={{ borderRadius: 1 }}>
            Nenhuma prova salva nesta pasta ainda.
          </Alert>
        ) : (
          <Grid container spacing={3}>
            {tests.map((t) => (
              <Grid item xs={12} sm={6} md={4} key={t.id}>
                <Paper
                  elevation={4}
                  onClick={() => navigate(`/provas/${t.id}`)}
                  sx={{
                    p: 3,
                    borderRadius: 1,
                    cursor: 'pointer',
                    transition: 'transform 0.2s',
                    '&:hover': { transform: 'translateY(-3px)' },
                  }}
                >
                  <Typography variant="h6" sx={{ fontWeight: 700, mb: 1 }}>
                    {t.name}
                  </Typography>
                  <Stack direction="row" spacing={1} sx={{ mb: 2 }}>
                    <Chip size="small" label={`Ano: ${t.year}`} />
                    <Chip size="small" icon={<QuizOutlinedIcon fontSize="small" />} label={`${t.questionCount ?? 0} q.`} />
                  </Stack>
                  <Button variant="outlined" fullWidth endIcon={<ArrowForwardIcon />}>
                    Visualizar Prova
                  </Button>
                </Paper>
              </Grid>
            ))}
          </Grid>
        )
      ) : isFlashcardFolder ? (
        <Box>
          {/* Barra de Filtros para Cards do Deck */}
          <Paper elevation={2} sx={{ p: 2.5, borderRadius: 1, mb: 3 }}>
            <Grid container spacing={2} alignItems="center">
              <Grid item xs={12} md={4}>
                <TextField
                  fullWidth
                  size="small"
                  placeholder="Buscar cards neste deck por texto..."
                  value={search}
                  onChange={(e) => handleSearchChange(e.target.value)}
                  InputProps={{
                    startAdornment: <SearchIcon sx={{ color: 'text.secondary', mr: 1 }} />,
                  }}
                />
              </Grid>

              <Grid item xs={12} sm={6} md={3}>
                <Autocomplete
                  size="small"
                  fullWidth
                  options={areas}
                  getOptionLabel={(option) => (typeof option === 'string' ? option : option.name)}
                  value={areas.find((a) => a.id === selectedAreaId) || null}
                  onChange={(_e, newValue) => {
                    handleAreaChange(newValue ? newValue.id : '');
                  }}
                  isOptionEqualToValue={(option, value) => option.id === value.id}
                  renderInput={(params) => (
                    <TextField {...params} label="Área" placeholder="Todas as áreas" />
                  )}
                />
              </Grid>

              <Grid item xs={12} sm={6} md={3}>
                <Autocomplete
                  size="small"
                  fullWidth
                  options={subjects}
                  getOptionLabel={(option) => (typeof option === 'string' ? option : option.name)}
                  value={subjects.find((s) => s.id === selectedSubjectId) || null}
                  onChange={(_e, newValue) => {
                    handleSubjectChange(newValue ? newValue.id : '');
                  }}
                  isOptionEqualToValue={(option, value) => option.id === value.id}
                  renderInput={(params) => (
                    <TextField {...params} label="Matéria" placeholder="Todas as matérias" />
                  )}
                />
              </Grid>

              <Grid item xs={12} md={2}>
                <Button
                  fullWidth
                  variant="outlined"
                  startIcon={<ClearIcon />}
                  onClick={handleClearFilters}
                  disabled={!hasActiveFilters}
                  sx={{ borderRadius: 1, height: 40, textTransform: 'none', fontWeight: 600 }}
                >
                  Limpar
                </Button>
              </Grid>
            </Grid>
          </Paper>

          {flashcards.length === 0 ? (
            <Alert
              severity="info"
              sx={{ borderRadius: 1 }}
              action={
                hasActiveFilters ? (
                  <Button color="inherit" size="small" onClick={handleClearFilters} sx={{ fontWeight: 700 }}>
                    Limpar Filtros
                  </Button>
                ) : undefined
              }
            >
              {hasActiveFilters
                ? 'Nenhum flashcard encontrado com os filtros selecionados neste deck.'
                : 'Nenhum flashcard salvo neste deck ainda.'}
            </Alert>
          ) : (
            <Grid container spacing={2.5}>
              {flashcards.map((card) => {
                const isFlipped = flippedCardIds.has(card.id);
                const isOwner = user?.id && card.createdByUser?.id === user.id;
                const canEdit = isOwner || isAdmin;
                const canDelete = isOwner || (isAdmin && card.isPublic);

                return (
                  <Grid item xs={12} sm={6} md={4} key={card.id}>
                    <Paper
                      elevation={3}
                      sx={{
                        p: 3,
                        borderRadius: 1,
                        height: 320,
                        display: 'flex',
                        flexDirection: 'column',
                        justifyContent: 'space-between',
                        overflow: 'hidden',
                        border: '1px solid',
                        borderColor: isFlipped ? PALETTE_COLORS.primary : 'divider',
                        backgroundColor: isFlipped
                          ? isDark
                            ? 'rgba(217, 183, 99, 0.06)'
                            : 'rgba(217, 183, 99, 0.08)'
                          : 'background.paper',
                        transition: 'all 0.2s ease',
                      }}
                    >
                      <Box sx={{ display: 'flex', flexDirection: 'column', flex: 1, minHeight: 0, overflow: 'hidden' }}>
                        {/* Top Metadata & Actions */}
                        <Box sx={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', mb: 1.5, gap: 1, flexWrap: 'wrap', flexShrink: 0 }}>
                          <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 0.8, alignItems: 'center', flex: 1, minWidth: 0 }}>
                            {card.areaName && (
                              <Chip
                                size="small"
                                label={card.areaName}
                                sx={{
                                  fontWeight: 700,
                                  maxWidth: '100%',
                                  backgroundColor: isDark ? 'rgba(255, 255, 255, 0.08)' : 'rgba(0, 0, 0, 0.06)',
                                  '& .MuiChip-label': {
                                    overflow: 'hidden',
                                    textOverflow: 'ellipsis',
                                    whiteSpace: 'nowrap',
                                  },
                                }}
                              />
                            )}
                            {card.subjectName && (
                              <Chip
                                size="small"
                                label={card.subjectName}
                                variant="outlined"
                                sx={{
                                  fontWeight: 600,
                                  maxWidth: '100%',
                                  '& .MuiChip-label': {
                                    overflow: 'hidden',
                                    textOverflow: 'ellipsis',
                                    whiteSpace: 'nowrap',
                                  },
                                }}
                              />
                            )}
                          </Box>

                          <Stack direction="row" spacing={0.5} alignItems="center" sx={{ flexShrink: 0, ml: 'auto' }}>
                            {/* Salvar / Mover para Pasta */}
                            <Tooltip title={card.folderId ? `Salvo na pasta "${card.folderName}" (Clique para alterar)` : 'Salvar em Pasta / Deck'}>
                              <IconButton
                                size="small"
                                onClick={() => {
                                  setSelectedCardForFolder(card);
                                  setSaveToFolderOpen(true);
                                }}
                              >
                                {card.folderId ? (
                                  <BookmarkIcon fontSize="small" sx={{ color: card.folderColor || PALETTE_COLORS.primary }} />
                                ) : (
                                  <BookmarkBorderIcon fontSize="small" />
                                )}
                              </IconButton>
                            </Tooltip>

                            <Tooltip title={card.isPublic ? 'Público' : 'Privado'}>
                              <IconButton
                                size="small"
                                onClick={() => isOwner && handleToggleFlashcardVisibility(card.id)}
                                disabled={!isOwner}
                                sx={{ cursor: isOwner ? 'pointer' : 'default' }}
                              >
                                {card.isPublic ? (
                                  <PublicIcon fontSize="small" sx={{ color: PALETTE_COLORS.success }} />
                                ) : (
                                  <LockOutlinedIcon fontSize="small" sx={{ color: PALETTE_COLORS.primary }} />
                                )}
                              </IconButton>
                            </Tooltip>

                            {canEdit && (
                              <Tooltip title="Editar flashcard">
                                <IconButton
                                  size="small"
                                  onClick={() => {
                                    setCardToEdit(card);
                                    setEditModalOpen(true);
                                  }}
                                >
                                  <EditIcon fontSize="small" />
                                </IconButton>
                              </Tooltip>
                            )}

                            {canDelete && (
                              <Tooltip title={isAdmin && !isOwner ? 'Excluir como Moderador Admin' : 'Excluir flashcard'}>
                                <IconButton
                                  size="small"
                                  onClick={() => handleDeleteFlashcard(card.id)}
                                  sx={{ color: 'text.secondary', '&:hover': { color: PALETTE_COLORS.danger } }}
                                >
                                  <DeleteOutlineIcon fontSize="small" />
                                </IconButton>
                              </Tooltip>
                            )}
                          </Stack>
                        </Box>

                        {/* Content Section */}
                        <Box sx={{ display: 'flex', flexDirection: 'column', flex: 1, minHeight: 0, my: 1, overflow: 'hidden' }}>
                          <Typography
                            variant="caption"
                            sx={{
                              fontWeight: 800,
                              color: isFlipped ? PALETTE_COLORS.primary : 'text.secondary',
                              display: 'block',
                              mb: 0.5,
                              flexShrink: 0,
                            }}
                          >
                            {isFlipped ? 'VERSO (RESPOSTA):' : 'FRENTE (PERGUNTA):'}
                          </Typography>

                          <Box
                            sx={{
                              flex: 1,
                              minHeight: 0,
                              overflowY: 'auto',
                              pr: 1,
                              '&::-webkit-scrollbar': {
                                width: '6px',
                              },
                              '&::-webkit-scrollbar-thumb': {
                                backgroundColor: isDark ? 'rgba(255, 255, 255, 0.2)' : 'rgba(0, 0, 0, 0.2)',
                                borderRadius: '3px',
                              },
                            }}
                          >
                            <Typography
                              variant="body1"
                              sx={{
                                fontWeight: isFlipped ? 500 : 700,
                                lineHeight: 1.5,
                                wordBreak: 'break-word',
                                overflowWrap: 'break-word',
                                whiteSpace: 'pre-line',
                              }}
                            >
                              {isFlipped ? card.back : card.front}
                            </Typography>
                          </Box>
                        </Box>
                      </Box>

                      {/* Bottom Actions */}
                      <Box sx={{ pt: 1.5, borderTop: '1px solid', borderColor: 'divider', display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexShrink: 0 }}>
                        <Button
                          size="small"
                          startIcon={<FlipCameraAndroidIcon />}
                          onClick={() => toggleCardFlip(card.id)}
                          sx={{ fontWeight: 700, textTransform: 'none' }}
                        >
                          {isFlipped ? 'Ver Pergunta' : 'Revelar Resposta'}
                        </Button>

                        {card.createdByUser && (
                          <Typography variant="caption" sx={{ color: 'text.secondary' }}>
                            Por: {card.createdByUser.name}
                          </Typography>
                        )}
                      </Box>
                    </Paper>
                  </Grid>
                );
              })}
            </Grid>
          )}
        </Box>
      ) : (
        questions.length === 0 ? (
          <Alert severity="info" sx={{ borderRadius: 1 }}>
            Nenhuma questão salva nesta pasta ainda.
          </Alert>
        ) : (
          questions.map((q) => (
            <QuestionCard
              key={q.id}
              question={q}
              onBookmarkClick={onBookmarkQuestion}
              isSavedInAnyFolder={true}
              onUpdated={(updatedQuestion) => {
                if (updatedQuestion) {
                  setQuestions((prev) =>
                    prev.map((item) => (item.id === updatedQuestion.id ? updatedQuestion : item))
                  );
                }
              }}
            />
          ))
        )
      )}

      {/* Modais de Edição e Salvar em Pasta */}
      <SaveFlashcardToFolderModal
        open={saveToFolderOpen}
        flashcard={selectedCardForFolder}
        onClose={() => {
          setSaveToFolderOpen(false);
          setSelectedCardForFolder(null);
        }}
        onSavedStatusChange={() => {
          if (id) loadFolderData(Number(id));
        }}
      />

      <EditFlashcardModal
        open={editModalOpen}
        flashcard={cardToEdit}
        onClose={() => {
          setEditModalOpen(false);
          setCardToEdit(null);
        }}
        onUpdated={() => {
          if (id) loadFolderData(Number(id));
        }}
      />

      <EditFolderModal
        open={editFolderModalOpen}
        folder={folder}
        onClose={() => setEditFolderModalOpen(false)}
        onUpdated={(updated) => {
          setFolder(updated);
          if (id) loadFolderData(Number(id));
        }}
      />

      <ExportDeckPdfModal
        open={exportPdfModalOpen}
        folder={folder}
        cardCount={flashcards.length}
        activeFilters={{
          areaId: selectedAreaId,
          subjectId: selectedSubjectId,
          search,
        }}
        onClose={() => setExportPdfModalOpen(false)}
      />
    </Box>
  );
};
